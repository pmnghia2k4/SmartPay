"""Run with the project's Python environment to regenerate the Android model."""

import argparse
import csv
import hashlib
import json
import re
import unicodedata
from pathlib import Path

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.model_selection import StratifiedKFold
from threadpoolctl import threadpool_limits


HERE = Path(__file__).resolve().parent
OUTPUT = HERE.parent / "app/src/main/resources/smartpay/expense-model.json"
STOP_WORDS = set("""
tk gd nd sd sdtk stk vnd dong d so du kha dung tai khoan ghi no co bi tru da
thanh toan thanh cong tai ma giao dich bang the pos visa mastercard so
ref rrn noi dung diengiai remarks transaction debit debited card purchase
available balance payment qr vnpay vn pay napas vietqr qrpay ck ct ft tktt
sgd trace tt gdtt transfer merchant kd ndck vcb bidv tcb mbbank mb agribank
momo zalopay vnptpay shb tpbank acb vpb vpbank vietinbank techcombank
sacombank vietcombank
""".split())
# These words provide context in pairs but should not be the only evidence for a suggestion.
WEAK_WORDS = set("""
mua do tien phi cho thang tra chi ban gui ho hang tai nha nuoc cua cong ty
ngay nap don thu them lai khac tam ung quan mot lan nguoi noi chuyen
""".split()) - STOP_WORDS
MIN_CONFIDENCE = 0.70
MIN_COVERAGE = 0.45
MIN_FEATURES = 5


def features(description):
    decomposed = unicodedata.normalize("NFD", description.lower().replace("đ", "d"))
    text = "".join(char for char in decomposed if not unicodedata.combining(char))
    previous = None
    for token in re.findall(r"[a-z0-9]+", text):
        if len(token) < 2 or not token.isalpha() or token in STOP_WORDS:
            continue
        # Keep the same three namespaces as ExpenseClassifier.Model on Android.
        yield "@" + token
        if previous:
            yield previous + "_" + token
        previous = token
        padded = f" {token} "
        for size in range(3, 6):
            for start in range(len(padded) - size + 1):
                yield padded[start:start + size]


def fit(rows):
    vectorizer = TfidfVectorizer(analyzer=features)
    matrix = vectorizer.fit_transform(row["description"] for row in rows)
    model = LogisticRegression(C=50, max_iter=1000, tol=1e-5)
    model.fit(matrix, [row["category"] for row in rows])
    return vectorizer, model


def validate(rows, additional=()):
    """Out-of-fold estimates for the ML model alone. Never read the Android evaluation fixture."""
    split = StratifiedKFold(n_splits=5, shuffle=True, random_state=417)
    correct = suggested = 0
    for train, test in split.split(rows, [r["category"] for r in rows]):
        vectorizer, model = fit([rows[i] for i in train] + list(additional))
        texts = [rows[i]["description"] for i in test]
        probabilities = model.predict_proba(vectorizer.transform(texts))
        for i, scores in zip(test, probabilities):
            grams = list(features(rows[i]["description"]))
            hits = [g for g in grams if g in vectorizer.vocabulary_]
            if len(set(hits)) < MIN_FEATURES or len(hits) < MIN_COVERAGE * len(grams):
                continue
            if not any(g.startswith("@") and g[1:] not in WEAK_WORDS for g in hits):
                continue
            prediction = model.classes_[scores.argmax()]
            if prediction != "UNKNOWN" and scores.max() >= MIN_CONFIDENCE:
                suggested += 1
                correct += int(prediction == rows[i]["category"])
    print(f"5-fold ML only: {correct} correct, {suggested} suggested, {len(rows)} total.")
    return {"correct": correct, "suggested": suggested, "total": len(rows)}


def compare_training(rows):
    """Score both versions on the same held-out rows in each original fold.

    The new examples are training-only. Android fixtures are not used for fitting here.
    """
    data = (HERE / "expense_examples.tsv").read_bytes().replace(b"\r\n", b"\n")
    base = b"".join(data.splitlines(keepends=True)[:1066])
    if hashlib.sha256(base).hexdigest() != "238b96065d38bc513227d29bbd5b8d51ab7ad8208c75a1abd8a9034eded95423":
        raise ValueError("The 1.6.0 training prefix has changed. Cannot use paired folds.")
    original = rows[:1065]
    results = {"previous": validate(original), "current": validate(original, rows[1065:]),
               "trainingSha256": hashlib.sha256(data).hexdigest()}
    return results


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--validate", action="store_true", help="Run 5-fold validation before export")
    parser.add_argument("--compare", action="store_true", help="Compare training sets on the same 5 folds")
    args = parser.parse_args()
    with (HERE / "expense_examples.tsv").open(encoding="utf-8") as source:
        rows = list(csv.DictReader(source, delimiter="\t"))
    comparison = compare_training(rows) if args.compare else None
    if args.validate or comparison:
        cross_validation = validate(rows)
    vectorizer, model = fit(rows)
    payload = {
        "minConfidence": MIN_CONFIDENCE,
        "minCoverage": MIN_COVERAGE,
        "minFeatures": MIN_FEATURES,
        "weakWords": sorted(WEAK_WORDS),
        "classes": model.classes_.tolist(),
        "stopWords": sorted(STOP_WORDS),
        "grams": vectorizer.get_feature_names_out().tolist(),
        "idf": vectorizer.idf_.round(8).tolist(),
        "weights": model.coef_.round(8).tolist(),
        "bias": model.intercept_.round(8).tolist(),
    }
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_text(json.dumps(payload, separators=(",", ":")) + "\n", encoding="utf-8")
    if comparison:
        comparison.update(full=cross_validation, modelSha256=hashlib.sha256(OUTPUT.read_bytes()).hexdigest())
        (HERE / "expense-validation.json").write_text(json.dumps(comparison, indent=2) + "\n", encoding="utf-8")
    print(f"Trained on {len(rows)} examples, exported {len(payload['grams'])} features.")


if __name__ == "__main__":
    with threadpool_limits(limits=1):
        main()
