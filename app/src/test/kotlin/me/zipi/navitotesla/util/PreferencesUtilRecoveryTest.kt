package me.zipi.navitotesla.util

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import me.zipi.navitotesla.TestApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.KeyStoreException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = TestApplication::class)
class PreferencesUtilRecoveryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val openFailure = KeyStoreException("master key unusable")

    @Before
    fun setUp() {
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.recordException(any(), any()) } returns Unit
        every { AnalysisUtil.warn(any(), any()) } returns Unit
        PreferencesUtil.resetStateForTest()
    }

    @After
    fun tearDown() {
        PreferencesUtil.resetStateForTest()
        unmockkAll()
    }

    private fun plainStore(): SharedPreferences = context.getSharedPreferences("recovery-test", Context.MODE_PRIVATE)

    @Test
    fun `저장소가 열리면 사용 가능하다`() =
        runTest {
            PreferencesUtil.openStore = { plainStore() }

            PreferencesUtil.initialize(context)

            assertTrue(PreferencesUtil.isAvailable())
            assertTrue(PreferencesUtil.put("key", "value"))
            assertEquals("value", PreferencesUtil.getString("key"))
        }

    @Test
    fun `열기에 실패하면 원인 예외만 한 번 보고하고 이후 호출은 기본값을 돌려준다`() =
        runTest {
            PreferencesUtil.openStore = { throw openFailure }

            PreferencesUtil.initialize(context)

            assertFalse(PreferencesUtil.isAvailable())
            assertEquals("default", PreferencesUtil.getString("key", "default"))
            assertFalse(PreferencesUtil.put("key", "value"))
            assertTrue(PreferencesUtil.getBooleanSync("flag", true))
            assertEquals(7L, PreferencesUtil.getLong("count", 7L))
            verify(exactly = 1) { AnalysisUtil.recordException(any(), any()) }
            // 테스트 실행 환경에서는 코루틴이 컨텍스트 경계를 넘는 예외를 복제하므로 인스턴스가 아닌 타입·메시지로 확인.
            verify(exactly = 1) {
                AnalysisUtil.recordException(
                    match { it is KeyStoreException && it.message == openFailure.message },
                    "prefs: init",
                )
            }
        }

    @Test
    fun `초기화하면 기존 저장소를 지우고 다시 쓸 수 있다`() =
        runTest {
            var wiped = 0
            PreferencesUtil.openStore = { throw openFailure }
            PreferencesUtil.wipeStore = { wiped++ }
            PreferencesUtil.initialize(context)
            PreferencesUtil.openStore = { plainStore() }

            assertTrue(PreferencesUtil.reset(context))

            assertEquals(1, wiped)
            assertTrue(PreferencesUtil.isAvailable())
            assertTrue(PreferencesUtil.put("key", "value"))
            assertEquals("value", PreferencesUtil.getString("key"))
        }

    @Test
    fun `초기화 후에도 열리지 않으면 실패를 알리고 사용 불가 상태로 남는다`() =
        runTest {
            PreferencesUtil.openStore = { throw openFailure }
            PreferencesUtil.wipeStore = { }
            PreferencesUtil.initialize(context)

            assertFalse(PreferencesUtil.reset(context))

            assertFalse(PreferencesUtil.isAvailable())
            verify(exactly = 1) { AnalysisUtil.recordException(openFailure, "prefs: reset") }
        }
}
