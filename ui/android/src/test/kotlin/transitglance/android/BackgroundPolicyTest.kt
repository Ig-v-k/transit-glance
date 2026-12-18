package transitglance.android

import kotlin.test.Test
import kotlin.test.assertEquals

class BackgroundPolicyTest {
    @Test
    fun `battery optimization off means every minute in any bucket`() {
        assertEquals(BackgroundState.UNLIMITED, BackgroundPolicy.state(ignoresBatteryOptimizations = true, standbyBucket = 45))
        assertEquals(BackgroundState.UNLIMITED, BackgroundPolicy.state(ignoresBatteryOptimizations = false, standbyBucket = null))
    }

    @Test
    fun `optimized app is fast only while active and slows down in lower buckets`() {
        assertEquals(BackgroundState.ACTIVE_FOR_NOW, BackgroundPolicy.state(false, 10))
        assertEquals(BackgroundState.THROTTLED, BackgroundPolicy.state(false, 20))
        assertEquals(BackgroundState.THROTTLED, BackgroundPolicy.state(false, 40))
        assertEquals(BackgroundState.RESTRICTED, BackgroundPolicy.state(false, 45))
    }

    @Test
    fun `restricted battery setting wins over everything`() {
        assertEquals(BackgroundState.RESTRICTED, BackgroundPolicy.state(ignoresBatteryOptimizations = false, standbyBucket = 10, backgroundRestricted = true))
    }
}
