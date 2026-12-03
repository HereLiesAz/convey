package compose.conveyance.tokens

import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ConveyExpressiveTypeTest {

    private val type = conveyExpressiveType()

    @Test
    fun trackingMatchesTheM3TypeScale() {
        assertEquals((-0.25).sp, type.displayLarge.letterSpacing)
        assertEquals(0.sp, type.displayMedium.letterSpacing)
        assertEquals(0.sp, type.headlineLarge.letterSpacing)
        assertEquals(0.sp, type.titleLarge.letterSpacing)
        assertEquals(0.15.sp, type.titleMedium.letterSpacing)
        assertEquals(0.1.sp, type.titleSmall.letterSpacing)
        assertEquals(0.5.sp, type.bodyLarge.letterSpacing)
        assertEquals(0.25.sp, type.bodyMedium.letterSpacing)
        assertEquals(0.4.sp, type.bodySmall.letterSpacing)
        assertEquals(0.1.sp, type.labelLarge.letterSpacing)
        assertEquals(0.5.sp, type.labelMedium.letterSpacing)
        assertEquals(0.5.sp, type.labelSmall.letterSpacing)
    }

    @Test
    fun stepResolvesRoleNamesAndAliases() {
        assertEquals(type.titleMedium, type.step("titleMedium"))
        assertEquals(type.labelLarge, type.step("labelLarge"))
        assertEquals(type.displayMedium, type.step("hero"))
        assertEquals(type.bodyMedium, type.step("body"))
        assertEquals(type.labelSmall, type.step("micro"))
    }

    @Test
    fun stepFailsFastOnAnUnknownName() {
        val failure = assertFailsWith<IllegalArgumentException> { type.step("bodyMediun") }

        assertEquals(true, "bodyMediun" in (failure.message ?: ""))
    }
}
