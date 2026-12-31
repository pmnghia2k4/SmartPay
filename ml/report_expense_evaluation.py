"""Build the Vietnamese report from the QA JVM's actual classifier outputs."""

import csv
import hashlib
import json
import re
import unicodedata
import xml.etree.ElementTree as ET
from collections import Counter
from html import escape
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CORPUS = ROOT / "app/src/test/resources/smartpay/expense-evaluation.json"
MODEL = ROOT / "app/src/main/resources/smartpay/expense-model.json"
BASELINE = ROOT / "ml/expense-baseline-1.5.4.json"
CUSTOM = CORPUS.with_name("custom-budget-evaluation.json")
XML = ROOT / "app/build/test-results/testQaUnitTest/TEST-com.example.smartpay.ExpenseEvaluationTest.xml"
LABELS = {"FOOD": "Ăn uống", "TRANSPORT": "Di chuyển", "SHOPPING": "Mua sắm",
          "HOUSING": "Nhà ở", "UNKNOWN": "Cần người dùng chọn"}
METHODS = {"keyword": "Chỉ dùng từ khóa", "hybrid": "Từ khóa + học máy"}


def fingerprint(text):
    folded = unicodedata.normalize("NFD", text.casefold().replace("đ", "d"))
    return " ".join(re.findall(r"[a-z0-9]+", "".join(c for c in folded if not unicodedata.combining(c))))


def load_run():
    if not XML.exists():
        raise ValueError("Hãy chạy gradlew.bat :app:testQaUnitTest trước.")
    suite = ET.parse(XML).getroot()
    if any(int(suite.get(key, "0")) for key in ("errors", "failures", "skipped")):
        raise ValueError("Lần đánh giá chưa hoàn thành.")
    prefix = "SMARTPAY_EVALUATION="
    runs = [json.loads(line[len(prefix):]) for line in suite.findtext("system-out", "").splitlines()
            if line.startswith(prefix)]
    if len(runs) != 1:
        raise ValueError("Thiếu kết quả phân loại Kotlin. Hãy chạy lại bộ kiểm thử QA.")
    run = runs[0]
    for file, field in ((CORPUS, "datasetSha256"), (CUSTOM, "customSha256"), (MODEL, "modelSha256")):
        if hashlib.sha256(file.read_bytes()).hexdigest() != run[field]:
            raise ValueError(f"Tệp {file.name} đã thay đổi. Hãy chạy lại bộ kiểm thử QA.")
    for file, field in ((CORPUS, "results"), (CUSTOM, "customResults")):
        groups = json.loads(file.read_text(encoding="utf-8"))
        expected = Counter((label, text) for label, descriptions in groups.items() for text in descriptions)
        if Counter((r["expected"], r["description"]) for r in run[field]) != expected:
            raise ValueError(f"Kết quả Kotlin không khớp {file.name}.")
    results = run["results"] + run["customResults"]
    with (ROOT / "ml/expense_examples.tsv").open(encoding="utf-8") as source:
        training = list(csv.DictReader(source, delimiter="\t"))
    held_out = {fingerprint(r["description"]) for r in results}
    if len(held_out) != len(results) or held_out.intersection(fingerprint(r["description"]) for r in training):
        raise ValueError("Có mô tả trùng sau khi chuẩn hóa trong bộ đánh giá hoặc với tập huấn luyện.")
    return run, len(training)


def ratio(n, d):
    return f"{n}/{d} ({100 * n / d:.1f}%)".replace(".", ",") if d else "—"


def table(headings, rows):
    head = "".join(f'<th scope="col">{escape(h)}</th>' for h in headings)
    body = "".join("<tr>" + "".join(f"<td>{escape(str(v))}</td>" for v in row) + "</tr>" for row in rows)
    return f"<div class='scroll'><table><thead><tr>{head}</tr></thead><tbody>{body}</tbody></table></div>"


def custom_report(rows):
    unknown = sum(r["expected"] == "UNKNOWN" for r in rows)
    eligible = len(rows) - unknown
    overview = []
    for key, name in [*METHODS.items(), ("bank", "Thông báo mô phỏng")]:
        offered = sum(r[key] != "UNKNOWN" for r in rows)
        right = sum(r["expected"] == r[key] != "UNKNOWN" for r in rows)
        skipped = sum(r["expected"] == r[key] == "UNKNOWN" for r in rows)
        overview.append([name, ratio(right, eligible), ratio(right, offered), offered - right, ratio(skipped, unknown)])
    metrics = table(["Chế độ", "Nhận diện đúng", "Đúng trong các gợi ý", "Gợi ý sai", "Để trống đúng"], overview)
    def label(text):
        return "Chờ chọn" if text == "UNKNOWN" else text
    details = table(["Mô tả", "Kỳ vọng", "Từ khóa", "Kết hợp", "Thông báo"],
                    [[r["description"], *[label(r[k]) for k in ("expected", "keyword", "hybrid", "bank")]]
                     for r in rows])
    return f"""<h2>Ngân sách tự tạo</h2>
<p>{len(rows)} mô tả mới gồm {eligible} khoản thuộc tám nhóm và {unknown} trường hợp cần để trống.
Phép thử bật cả tám ngân sách tự tạo và bốn ngân sách mặc định, chưa có lịch sử cá nhân.
Mỗi chế độ sử dụng lại cùng bộ mô tả.</p>{metrics}
<details><summary>Xem từng mẫu ngân sách tự tạo</summary>{details}</details>"""


def percent(value):
    return f"{value * 100:.1f}%".replace(".", ",")


def measures(rows, label=None):
    """Micro scores ignore the abstention label, but penalize missed labels and false guesses."""
    offered = sum(r["hybrid"] != "UNKNOWN" and label in (None, r["hybrid"]) for r in rows)
    expected = sum(r["expected"] != "UNKNOWN" and label in (None, r["expected"]) for r in rows)
    right = sum(r["expected"] == r["hybrid"] != "UNKNOWN" and label in (None, r["expected"]) for r in rows)
    return right, offered, expected


def score_row(name, numbers):
    hits, guesses, labelled = numbers
    return [name, labelled, guesses, hits, percent(hits / guesses) if guesses else "—",
            percent(hits / labelled) if labelled else "—",
            percent(2 * hits / (guesses + labelled)) if guesses + labelled else "—"]


def score_table(data):
    return table(["Nhóm", "Có nhãn", "Gợi ý", "Đúng", "Precision", "Recall", "F1"], data)


def confusion(rows, title):
    names = list(dict.fromkeys(x[key] for x in rows for key in ("expected", "hybrid") if x[key] != "UNKNOWN"))
    matrix = Counter((r["expected"], r["hybrid"]) for r in rows)
    metrics = score_table([score_row(LABELS.get(k, k), measures(rows, k)) for k in names])
    names.append("UNKNOWN")

    def label(k):
        return escape("Để trống" if k == "UNKNOWN" else LABELS.get(k, k))

    top = "".join(f'<th scope="col">{label(k)}</th>' for k in names)
    body = []
    for actual in names:
        cells = []
        for predicted in names:
            value = matrix[actual, predicted]
            status = ("empty" if not value else "match" if actual == predicted else
                      "defer" if predicted == "UNKNOWN" else "error")
            cells.append(f'<td class="{status}">{value}</td>')
        body.append(f'<tr><th scope="row">{label(actual)}</th>{"".join(cells)}</tr>')
    return f"""<details open class="matrix"><summary>{escape(title)}</summary>{metrics}
<p>Hàng là nhãn kỳ vọng, cột là kết quả ứng dụng. Ô xanh là kết quả đúng, ô vàng là khoản cần chọn tay và ô đỏ là gợi ý sai.</p>
<div class="scroll"><table><thead><tr><th>Kỳ vọng ↓</th>{top}</tr></thead>
<tbody>{''.join(body)}</tbody></table></div></details>"""


def model_validation(run):
    path = ROOT / "ml/expense-validation.json"
    if not path.exists():
        return ""
    validation = json.loads(path.read_text(encoding="utf8"))
    source = (ROOT / "ml/expense_examples.tsv").read_bytes().replace(b"\r\n", b"\n")
    if (validation["modelSha256"] != run["modelSha256"] or
            validation["trainingSha256"] != hashlib.sha256(source).hexdigest()):
        raise ValueError("Hãy cập nhật kiểm tra chéo bằng train_expense_model.py --compare.")
    results = []
    for key, name in (("previous", "Trước khi bổ sung"), ("current", "Thêm 192 mẫu khi học"),
                      ("full", "Kiểm tra trên toàn bộ tập mới")):
        s = validation[key]
        results.append([name, s["total"], s["correct"], s["suggested"] - s["correct"],
                        s["total"] - s["suggested"], ratio(s["correct"], s["suggested"])])
    rows = table(["Huấn luyện", "Số mẫu đo", "Đúng", "Sai", "Để trống", "Đúng trong số gợi ý"], results)
    return f"""<h2>Kiểm tra chéo mô hình học máy</h2>
<p>Chia dữ liệu thành 5 phần theo tỷ lệ nhãn. Mỗi lần, mô hình học từ 4 phần và dự đoán phần còn lại.
Hai dòng đầu dùng cùng cách chia 1.065 mẫu. Ở dòng thứ hai, 192 mô tả mới chỉ được thêm vào phần học.</p>{rows}
<p>Dòng cuối chia lại toàn bộ 1.257 mẫu. Phép đo chỉ dùng TF-IDF và hồi quy logistic, chưa áp dụng
từ khóa hoặc các lựa chọn của người dùng. Nhãn mơ hồ được phép để trống. Kết quả này không cộng vào số mẫu kiểm thử ứng dụng.</p>"""


def recurring_replay():
    suite = XML.with_name("TEST-com.example.smartpay.SpendingPatternsTest.xml")
    if not suite.exists():
        return ""
    doc = ET.parse(suite).getroot()
    if any(int(doc.get(k, "0")) for k in ("errors", "failures", "skipped")):
        raise ValueError("Kiểm thử khoản định kỳ chưa đạt.")
    def money(n):
        return f"{n:,.0f} đ".replace(",", ".")
    def values(prefix):
        trials = [tuple(map(int, x.split(",")[1:])) for x in doc.findtext("system-out", "").splitlines()
                  if x.startswith(prefix + ",")]
        if sorted(t[0] for t in trials) != [1, 7, 15, 23] or any(t[1] != 12 for t in trials):
            raise ValueError("Thiếu kết quả dự báo hằng tháng.")
        return table(["Ngày lập dự báo", "Số tháng", "MAE trước khi tách", "MAE sau khi tách"],
                     [[day, count, money(old / count), money(new / count)] for day, count, old, new in trials])
    return f"""<h2>Dự báo khi có tiền nhà hằng tháng</h2>
<p>Mô phỏng 12 tháng của năm 2025 với lịch sử từ tháng 10/2024. Cả hai cách tính chỉ dùng dữ liệu đến ngày lập dự báo.
MAE là mức chênh lệch tuyệt đối trung bình giữa tổng dự báo và tổng thực chi. Giá trị càng thấp thì dự báo càng sát.</p>
<h3>Chi tiêu thay đổi theo ngày</h3>
<p>Chi từ 45.000 đến 105.000 đ mỗi ngày, cộng 50.000 đ vào cuối tuần. Tiền nhà từ 2,9 đến 3,1 triệu đồng,
trả vào ngày 19, 20 hoặc 21, mỗi tháng một giao dịch riêng.</p>
{values("VARIABLE_REPLAY")}<h3>Chi tiêu cố định</h3>
<p>Mỗi ngày chi 80.000 đ và trả riêng 3.000.000 đ tiền nhà vào ngày 2.</p>
{values("MONTHLY_REPLAY")}<p>Sai số bằng 0 trong kịch bản cố định vì có đủ lịch sử và lịch chi lặp lại chính xác.
Kết quả mô phỏng không đại diện cho người dùng thật. Việc nhận diện đòi hỏi các giao dịch có nội dung
tương tự trong ba tháng liên tiếp và danh mục đã xác nhận.</p>"""


def evaluation_overview(run):
    base, custom = run["results"], run["customResults"]
    rows = base + custom
    hits, offers, known = measures(rows)
    ambiguous = sum(r["expected"] == r["hybrid"] == "UNKNOWN" for r in rows)
    previous = json.loads((ROOT / "ml/expense-baseline-1.6.0.json").read_text(encoding="utf-8"))
    change = ""
    if all(previous[key] == run[key] for key in ("datasetSha256", "customSha256")):
        delta = []
        for label, key, data in [("Mặc định", "base", base), ("Tự tạo", "custom", custom)]:
            correct, _, targets = measures(data)
            old = previous[key]["correct"]
            delta.append([label, ratio(old, targets), ratio(correct, targets), f"{correct - old:+d}"])
        change = "<h3>So với bản 1.6.0 trên cùng bộ mô tả</h3>" + table(
            ["Nhóm", "1.6.0", "1.7.0", "Thay đổi số gợi ý đúng"], delta)
    stats = score_table([score_row(name, measures(sample)) for name, sample in (
        ("Mặc định", base), ("Tự tạo", custom), ("Tổng hợp", rows))])
    return f"""<section class="highlights">
<div><strong>{hits}/{known}</strong>Nhận diện đúng các khoản có nhãn</div>
<div><strong>{offers - hits}</strong>Gợi ý sai</div>
<div><strong>{sum(r['hybrid'] == 'UNKNOWN' and r['expected'] != 'UNKNOWN' for r in rows)}</strong>Cần chọn tay dù có nhãn</div>
<div><strong>{ambiguous}/{len(rows) - known}</strong>Để trống đúng khi mơ hồ</div></section>
<h2>Phân loại trong ứng dụng</h2>{stats}
<p>Precision là tỷ lệ đúng trong các gợi ý. Recall là tỷ lệ nhận diện đúng trong các khoản có nhãn.
F1 là trung bình điều hòa của hai tỷ lệ. Dòng tổng hợp cộng số lượng trước khi tính tỷ lệ (micro).
Khoản mơ hồ để trống đúng được báo cáo riêng. Các mẫu đã dùng để kiểm tra hồi quy nên cần đánh giá thêm trên dữ liệu mới.</p>
{change}{model_validation(run)}{recurring_replay()}
<h2>Ma trận nhầm lẫn và kết quả theo từng danh mục</h2>
{confusion(base, "Bốn danh mục mặc định")}{confusion(custom, "Tám nhóm ngân sách tự tạo")}"""


def report():
    run, training_size = load_run()
    rows, model_hash, dataset_hash = run["results"], run["modelSha256"], run["datasetSha256"]
    size = len(rows)
    unknown = sum(r["expected"] == "UNKNOWN" for r in rows)
    baseline = json.loads(BASELINE.read_text(encoding="utf-8"))
    comparison = []
    for key, title in (("hybrid", "Mô tả gốc"), ("bank", "Thông báo mô phỏng")):
        if baseline["datasetSha256"] == dataset_hash:
            old = baseline[key]
            comparison.append([title, baseline["version"], ratio(old["suggested"], size),
                               ratio(old["correct"], old["suggested"]), old["suggested"] - old["correct"],
                               ratio(old["correct"], size - unknown), ratio(old["abstainedUnknown"], unknown)])
        offered = sum(r[key] != "UNKNOWN" for r in rows)
        right = sum(r[key] == r["expected"] != "UNKNOWN" for r in rows)
        abstained = sum(r[key] == r["expected"] == "UNKNOWN" for r in rows)
        comparison.append([title, "Hiện tại", ratio(offered, size), ratio(right, offered), offered - right,
                           ratio(right, size - unknown), ratio(abstained, unknown)])
    changes = table(["Đầu vào", "Phiên bản", "Có gợi ý", "Đúng trong số gợi ý", "Sai",
                     "Đúng trên nhóm có danh mục", "Để trống đúng"], comparison)
    overview, breakdown = [], []
    for method, name in METHODS.items():
        matrix = Counter((r["expected"], r[method]) for r in rows)
        suggested = sum(n for (_, p), n in matrix.items() if p != "UNKNOWN")
        correct = sum(matrix[label, label] for label in LABELS if label != "UNKNOWN")
        declined_unknown = matrix["UNKNOWN", "UNKNOWN"]
        overview.append([name, ratio(correct, suggested), ratio(suggested, size),
                         suggested - correct, ratio(declined_unknown, unknown)])
        for label in LABELS:
            support = sum(n for (gold, _), n in matrix.items() if gold == label)
            breakdown.append([name, LABELS[label], support, matrix[label, label],
                              support - matrix[label, label] - (matrix[label, "UNKNOWN"] if label != "UNKNOWN" else 0),
                              matrix[label, "UNKNOWN"] if label != "UNKNOWN" else "—"])
    added = [r for r in rows if r["keyword"] == "UNKNOWN" and r["hybrid"] != "UNKNOWN"]
    added_correct = sum(r["expected"] == r["hybrid"] for r in added)
    summary = table(["Phương pháp", "Đúng trong số đã gợi ý", "Tỷ lệ có gợi ý", "Gợi ý sai", "Để trống đúng ở nhóm cần chọn"], overview)
    categories = table(["Phương pháp", "Nhãn kỳ vọng", "Số mẫu", "Xử lý đúng", "Gợi ý sai", "Bỏ sót gợi ý"], breakdown)
    wrong = [r for r in rows if r["hybrid"] not in ("UNKNOWN", r["expected"])]
    errors = table(["Mô tả", "Nhãn kỳ vọng", "Gợi ý của SmartPay", "Nguồn gợi ý"],
                   [[r["description"], LABELS[r["expected"]], LABELS[r["hybrid"]],
                     "Học máy" if r["keyword"] == "UNKNOWN" else "Quy tắc từ khóa"] for r in wrong])
    if not wrong:
        errors = "<p>Không ghi nhận gợi ý sai trong lần kiểm tra này. Các khoản để trống vẫn cần được phân loại.</p>"
    details = table(["Mô tả đánh giá", "Nhãn kỳ vọng", *METHODS.values(), "Thông báo mô phỏng"],
                    [[r["description"], LABELS[r["expected"]], LABELS[r["keyword"]], LABELS[r["hybrid"]],
                      LABELS[r["bank"]]] for r in rows])
    return f"""<!doctype html>
<html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>SmartPay 1.7.0 · Đánh giá phân loại và dự báo chi tiêu</title>
<style>
* {{ box-sizing: border-box }} body {{ margin: 0 auto; max-width: 1000px; padding: 2rem 1rem;
font: 16px/1.55 system-ui,sans-serif; color: #252334 }} h1,h2 {{ line-height: 1.2 }}
h2 {{ margin-top: 2rem }} .scroll {{ overflow-x: auto }} table {{ border-collapse: collapse; width: 100% }}
th,td {{ padding: .45rem .6rem; text-align: left; border-bottom: 1px solid #dbd9e2 }}
th {{ background: #f0edf8 }} tbody tr:nth-child(even) {{ background: #faf9fc }}
summary {{ cursor: pointer }} code {{ overflow-wrap: anywhere }}
.highlights {{ display:grid; grid-template-columns:repeat(auto-fit,minmax(175px,1fr)); gap:12px; margin:1.5rem 0 }}
.highlights div {{ background:#f5f2ff; border-radius:14px; padding:16px; font-size:.92rem }}
.highlights strong {{ display:block; font-size:1.8rem; color:#5223b6 }}
.matrix summary {{ padding:.7rem 0; font-weight:650; color:#51239f }}
.matrix table {{ margin-bottom:1rem; font-variant-numeric:tabular-nums }}
.matrix th {{ min-width:4.2rem }} .matrix td {{ text-align:center }}
.matrix tr td:first-child {{ text-align:left }}
.matrix .match {{ background:#cef4df; color:#0b563d; font-weight:700 }}
.matrix .defer {{ background:#ffedbc; color:#704306 }}
.matrix .error {{ background:#ffe0e4; color:#962034 }}
.matrix .empty {{ color:#7c778e }} .matrix th[scope=row] {{ position:sticky; left:0 }}
@media print {{ .scroll {{ overflow: visible }} tr {{ break-inside: avoid }} }}
</style>
<main><h1>SmartPay 1.7.0 · Phân loại và dự báo chi tiêu</h1>
<p><strong>Phạm vi thử nghiệm</strong> gồm {len(run["customResults"]) + size} mô tả tự soạn,
độc lập về câu chữ với {training_size} mẫu huấn luyện. Hai bộ đánh giá sử dụng các ngân sách khác nhau.
Độ chính xác trong các gợi ý chỉ tính trên những khoản mà ứng dụng đã đưa ra lựa chọn.</p>
{evaluation_overview(run)}
{custom_report(run["customResults"])}
<h2>Bốn danh mục mặc định</h2>
<p>Bộ cũ đã được dùng để tìm lỗi và kiểm tra hồi quy. Kết quả sau khi sửa các lỗi đã biết
không phải ước lượng độc lập về độ chính xác trên người dùng mới.</p>
<p>Bộ đánh giá có {size} mô tả, trong đó {size - unknown} mẫu thuộc bốn danh mục và {unknown} mẫu cần để trống.
Các số liệu đo trên dữ liệu tự soạn, chưa phản ánh độ chính xác trên giao dịch ngân hàng thực tế.</p>
{changes}
<p>Ở phép thử thông báo, mỗi mô tả gốc được đặt vào cùng một mẫu có số tiền, nội dung VIETQR CK,
mã giao dịch và số dư. Ứng dụng xử lý qua BankNotificationParser. Hai phép thử dùng chung {size}
mô tả nên không cộng gộp kết quả. Mốc cũ chỉ hiển thị khi mã kiểm tra của bộ đánh giá khớp.</p>
<h2>Đóng góp của học máy trên mô tả gốc</h2>
<p>So sánh hai chế độ trên cùng {size} mô tả chi tiêu tiếng Việt. Chế độ kết hợp đưa ra thêm
<strong>{len(added)} gợi ý</strong> ở những mẫu từ khóa để trống. Trong số đó có {added_correct} gợi ý đúng
và {len(added) - added_correct} gợi ý sai.</p>
{summary}
<p>Tỷ lệ đúng chỉ xét các mẫu được gợi ý một trong bốn danh mục. Tỷ lệ có gợi ý dùng toàn bộ {size} mẫu làm mẫu số.
Khi mô tả mơ hồ hoặc nằm ngoài bốn danh mục, kết quả kỳ vọng là để người dùng chọn.</p>
<h2>Kết quả theo danh mục</h2>{categories}
<p>Ở bốn danh mục chi tiêu, “bỏ sót gợi ý” là trường hợp có nhãn kỳ vọng nhưng app để trống.
Ở nhóm cần người dùng chọn, để trống được tính là xử lý đúng.</p>
<h2>Các trường hợp SmartPay gợi ý sai</h2>{errors}
<h2>Dữ liệu và cách đo</h2>
<p>Bộ đánh giá gồm {size} mô tả tự soạn và gán nhãn trước khi chạy, trong đó {unknown} mô tả
mơ hồ hoặc ngoài phạm vi. Có cả mô tả có dấu, không dấu, tên thương hiệu và trường hợp từ khóa dễ gây nhầm.
Đã đối chiếu với {training_size} mô tả huấn luyện sau khi chuẩn hóa chữ hoa, dấu tiếng Việt,
khoảng trắng và dấu câu. Số mô tả trùng nguyên câu sau chuẩn hóa là 0. Hai bộ vẫn có thể dùng chung từ và chủ đề.</p>
<p>Bài kiểm thử chạy bộ phân loại Kotlin của ứng dụng trên JVM. Hai chế độ dùng cùng bộ quy tắc.
Chế độ kết hợp gọi mô hình đã đóng gói khi từ khóa chưa chọn được danh mục.
Phép đo chỉ đánh giá bước chọn danh mục từ mô tả khoản chi. Tỷ lệ trên giao dịch thực tế còn phụ thuộc
vào cách ngân hàng viết nội dung và tần suất mỗi loại chi tiêu.</p>
<details><summary>Xem kết quả của từng mô tả ({size} mẫu)</summary>{details}</details>
<h2>Chạy lại</h2>
<p>Từ thư mục dự án, dùng môi trường Python đã cài scikit-learn rồi chạy các lệnh sau.</p>
<pre><code>python ml/train_expense_model.py --compare</code></pre>
<pre><code>.\\gradlew.bat :app:testQaUnitTest
python ml/report_expense_evaluation.py</code></pre>
<p>Mã SHA-256 của mô hình <code>{model_hash}</code><br>
Mã SHA-256 của bộ đánh giá <code>{dataset_hash}</code><br>
Mã SHA-256 của bộ ngân sách tự tạo <code>{run["customSha256"]}</code></p></main></html>
"""


if __name__ == "__main__":
    path = ROOT / "ml/expense-evaluation.html"
    path.write_text(report(), encoding="utf-8")
    print(path)
