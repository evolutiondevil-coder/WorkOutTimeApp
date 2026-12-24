package bg.evolution.ritam.ui.home

import bg.evolution.ritam.core.Pose
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BioPickTest {
    @Test fun aTapAddsAndTakesAway() {
        assertThat(picked(setOf(Pose.STANCE), Pose.SHAKE)).containsExactly(Pose.STANCE, Pose.SHAKE)
        assertThat(picked(setOf(Pose.STANCE, Pose.SHAKE), Pose.STANCE)).containsExactly(Pose.SHAKE)
    }

    @Test fun theForwardBendComesAndStaysWithTheBow() {
        assertThat(picked(setOf(Pose.STANCE), Pose.BOW)).containsExactly(Pose.STANCE, Pose.BOW, Pose.BEND)
        assertThat(picked(setOf(Pose.STANCE, Pose.BOW), Pose.BEND)).containsExactly(Pose.STANCE, Pose.BOW, Pose.BEND)
        assertThat(picked(setOf(Pose.BOW, Pose.BEND), Pose.BOW)).containsExactly(Pose.BEND)
    }

    @Test fun oneAlwaysStays() {
        assertThat(picked(setOf(Pose.KICK), Pose.KICK)).containsExactly(Pose.KICK)
    }
}
