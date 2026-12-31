package com.example.smartpay

import com.example.smartpay.cloud.*
import org.junit.Assert.*
import org.junit.Test

class PasswordRecoveryTest {
    @Test fun challengeUsesSha256AndANewVerifierEachTime() {
        val sample = RecoveryRequest("qa@example.test", "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk", 10)
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", sample.challenge())
        val a = RecoveryRequest.create(" qa@example.test ")
        val b = RecoveryRequest.create("qa@example.test")
        assertEquals("qa@example.test", a.email)
        assertTrue(a.verifier.matches(Regex("[A-Za-z0-9_-]{43}")))
        assertNotEquals(a.verifier, b.verifier)
        assertNotEquals(a.verifier, a.challenge())
        assertTrue(a.validAt(a.created))
        assertFalse(a.validAt(a.created - 1))
        assertFalse(a.validAt(a.created + 3_600_000L))
    }

    @Test fun acceptsOnlyAnUnambiguousCodeOnTheExactReturnAddress() {
        val base = recoveryRedirect("smartpay")
        assertEquals("smartpay://auth/reset-password", base)
        assertEquals("test-code", recoveryCode("$base?code=test-code", "smartpay"))
        assertNull(recoveryCode("$base?code=first&code=second", "smartpay"))
        assertNull(recoveryCode("$base?code=first", "smartpay-qa"))
        assertNull(recoveryCode("$base#error=access_denied", "smartpay"))
        assertNull(recoveryCode("$base#access_token=unsafe", "smartpay"))
        assertNull(recoveryCode("$base?code=hello#access_token=unsafe", "smartpay"))
        assertNull(recoveryCode("smartpay://other/reset-password?code=fake", "smartpay"))
        assertNull(recoveryCode("smartpay://auth/reset-password/other?code=fake", "smartpay"))
        assertNull(recoveryCode("$base?code=", "smartpay"))
        assertNull(recoveryCode(null, "smartpay"))
    }
}
