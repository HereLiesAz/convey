package compose.conveyance

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import com.hereliesaz.conveyance.Weight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ConveyInertiaTest {

    @Test
    fun practiceFloorPreservesStakesForHeavyAndIrreversibleActs() {
        val alter = Act.alter(
            id = "note.rename",
            subject = SubjectId("note.1"),
            target = ElementId("note.1"),
            property = "title",
        )
        val send = Act.send(
            id = "invoice.send",
            subject = SubjectId("inv.1"),
            to = ElementId("client"),
        )
        val restore = Act.create(
            id = "note.restore",
            subject = SubjectId("note.1"),
            into = ElementId("notes"),
        )
        val destroyReversible = Act.destroy(
            id = "note.delete",
            subject = SubjectId("note.1"),
            target = ElementId("notes"),
            inverse = restore,
        )
        val destroyIrreversible = Act.destroyIrreversibly(
            id = "submission.finalise",
            subject = SubjectId("sub.1"),
            target = ElementId("authority"),
        )

        assertEquals(0.35f, conveyPracticeFloorFor(alter))
        assertEquals(0.55f, conveyPracticeFloorFor(send))
        assertEquals(0.85f, conveyPracticeFloorFor(destroyReversible))
        assertEquals(1.0f, conveyPracticeFloorFor(destroyIrreversible))

        // After 10,000 operations, irreversible Heavy destruction never speeds up.
        assertEquals(1.0f, conveyPracticeDecay(10_000, destroyIrreversible))
        assertTrue(conveyPracticeDecay(10_000, destroyReversible) >= 0.85f)
        assertTrue(conveyPracticeDecay(10_000, alter) < 0.40f)
    }

    @Test
    fun weightedByShapesSpringAndTweenByInertia() {
        val baseSpring = spring<Float>(dampingRatio = 0.8f, stiffness = 400f)
        val light = baseSpring.weightedBy(Weight.Light) as SpringSpec<Float>
        val medium = baseSpring.weightedBy(Weight.Medium) as SpringSpec<Float>
        val heavy = baseSpring.weightedBy(Weight.Heavy) as SpringSpec<Float>

        assertTrue(light.stiffness > medium.stiffness)
        assertTrue(medium.stiffness > heavy.stiffness)
        assertEquals(1.0f, heavy.dampingRatio)

        val baseTween = tween<Float>(durationMillis = 200)
        assertEquals(160, (baseTween.weightedBy(Weight.Light) as TweenSpec<Float>).durationMillis)
        assertEquals(200, (baseTween.weightedBy(Weight.Medium) as TweenSpec<Float>).durationMillis)
        assertEquals(290, (baseTween.weightedBy(Weight.Heavy) as TweenSpec<Float>).durationMillis)

        val reduced = snap<Float>()
        assertSame(reduced, reduced.weightedBy(Weight.Heavy))
    }

    @Test
    fun opticalGradeDeepensWithWeightOnlyWhenPressed() {
        assertEquals(0f, conveyOpticalGradeFor(Weight.Heavy, pressed = false))
        assertTrue(conveyOpticalGradeFor(Weight.Light, true) < conveyOpticalGradeFor(Weight.Medium, true))
        assertTrue(conveyOpticalGradeFor(Weight.Medium, true) < conveyOpticalGradeFor(Weight.Heavy, true))
    }
}
