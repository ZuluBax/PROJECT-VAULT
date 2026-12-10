package app.projectvault.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.projectvault.android.feature.qrscanner.QrCodeDecoder
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.OtpAuthUriParser
import app.projectvault.android.totp.ProvisioningError
import app.projectvault.android.totp.ProvisioningResult
import app.projectvault.android.totp.TotpParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the real zxing-cpp native library on the device's CPU (arm64 on the phone, x86_64 on the emulator). */
@RunWith(AndroidJUnit4::class)
class QrCodeDecoderTest {
    private fun asset(name: String): Bitmap =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { BitmapFactory.decodeStream(it) }

    @Test fun decodesOtpauthQrIntoValidAccount() {
        val text = QrCodeDecoder().decode(asset("test_otpauth_qr.png"))
        val result = OtpAuthUriParser.parse(text!!)
        assertTrue(result is ProvisioningResult.Valid)
        val data = (result as ProvisioningResult.Valid).data
        assertEquals("Example Co", data.issuer)
        assertEquals("alice@example.com", data.accountName)
        assertEquals(TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP")), data.parameters)
    }

    @Test fun ordinaryQrIsRejectedWithClearMessage() {
        val text = QrCodeDecoder().decode(asset("test_plain_url_qr.png"))
        assertEquals("https://example.com/not-a-2fa-code", text)
        assertEquals(ProvisioningResult.Invalid(listOf(ProvisioningError.NOT_OTPAUTH)), OtpAuthUriParser.parse(text!!))
    }

    @Test fun blankImageGivesNothing() {
        val blank = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertNull(QrCodeDecoder().decode(blank))
    }
}
