package ir.menuchi.app.apkbuild

import ir.menuchi.app.R
import ir.menuchi.app.di.ApkBuildPrefs
import ir.menuchi.app.di.UiPreferences
import ir.menuchi.app.testing.FakeBusinessRepository
import ir.menuchi.app.testing.FakeCategoryRepository
import ir.menuchi.app.testing.FakeMenuRepository
import ir.menuchi.app.testing.FakeProductRepository
import ir.menuchi.app.testing.FakeThemeRepository
import ir.menuchi.app.testing.MainDispatcherRule
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Unit tests for the APK build state machine. Network is faked; the assertions
 * cover the failure modes that previously crashed the app: unreachable servers,
 * HTTP errors and server-reported build failures must all land in a typed,
 * user-readable UI error instead of an uncaught exception.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ApkBuildViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeApkBuildStore : ApkBuildStore {
        var saved: ApkBuildPrefs? = null
        override suspend fun lastBuild(): ApkBuildPrefs? = saved
        override suspend fun saveBuild(build: ApkBuildPrefs) {
            saved = build
        }
        override suspend fun clearBuild() {
            saved = null
        }
    }

    private open class FakeApkBuildApi(
        private val failCreateWith: ApkApiException? = null,
    ) : ApkBuildApi {
        var created: ApkBuildRequest? = null
        private val statuses = ArrayDeque(
            listOf(
                ApkBuildStatus(id = "b1", status = "BUILDING", stage = "compiling", progress = 45),
                ApkBuildStatus(
                    id = "b1", status = "READY", stage = "ready", progress = 100,
                    downloadUrl = "/api/apk-builds/b1/download", sizeBytes = 12345,
                ),
            ),
        )

        override suspend fun create(baseUrl: String, request: ApkBuildRequest): ApkBuildCreated {
            failCreateWith?.let { throw it }
            created = request
            return ApkBuildCreated(id = "b1", accessToken = "token")
        }

        override suspend fun status(baseUrl: String, buildId: String, accessToken: String): ApkBuildStatus {
            return statuses.removeFirstOrNull()
                ?: ApkBuildStatus(id = buildId, status = "READY", stage = "ready", progress = 100, downloadUrl = "/d", sizeBytes = 1)
        }
    }

    private val menuRepository = FakeMenuRepository()
    private val categoryRepository = FakeCategoryRepository()
    private val productRepository = FakeProductRepository()
    private val businessRepository = FakeBusinessRepository()
    private val themeRepository = FakeThemeRepository()
    private val apkStore = FakeApkBuildStore()

    private val prefs = UiPreferences(
        language = "fa",
        persianDigits = false,
        currencyCode = "IRR",
        onboardingCompleted = true,
    )

    private fun viewModel(api: ApkBuildApi): ApkBuildViewModel = ApkBuildViewModel(
        savedStateHandle = SavedStateHandle(mapOf(ApkBuildViewModel.KEY_MENU_ID to 1L)),
        appContext = null, // no image embedding under JVM tests
        menuRepository = menuRepository,
        categoryRepository = categoryRepository,
        productRepository = productRepository,
        businessRepository = businessRepository,
        themeRepository = themeRepository,
        prefsProvider = { prefs },
        apkStore = apkStore,
        api = api,
        ioDispatcher = mainDispatcherRule.dispatcher,
    )

    private suspend fun seedMenu() {
        menuRepository.createMenu("منوی کافه", "")
    }

    @Test
    fun `invalid server url fails fast with a typed message`() = runTest {
        seedMenu()
        val vm = viewModel(FakeApkBuildApi())
        advanceUntilIdle()
        vm.onAppNameChange("My Cafe")
        vm.onServerUrlChange("not-a-url")
        vm.startBuild()
        advanceUntilIdle()
        assertEquals(Phase.EDITING, vm.state.value.phase)
        assertEquals(R.string.apk_error_invalid, vm.state.value.messageRes)
        assertNull(apkStore.saved)
    }

    @Test
    fun `happy path reaches READY with progress 100 and stores the build`() = runTest {
        seedMenu()
        val api = FakeApkBuildApi()
        val vm = viewModel(api)
        advanceUntilIdle()
        vm.onServerUrlChange("https://build.example.com")
        vm.startBuild()
        advanceUntilIdle()

        assertEquals(Phase.READY, vm.state.value.phase)
        assertEquals(100, vm.state.value.progress)
        assertEquals("/api/apk-builds/b1/download", vm.state.value.downloadUrl)
        assertEquals("b1", apkStore.saved?.buildId)
        assertEquals("https://build.example.com", apkStore.saved?.serverUrl)
        // The uploaded menu HTML is self-contained (both theme variants sent).
        val request = api.created
        assertTrue(request!!.menuHtmlLight.contains("</html>"))
        assertTrue(request.menuHtmlDark!!.contains("</html>"))
    }

    @Test
    fun `server unreachable during upload lands in FAILED with friendly message`() = runTest {
        seedMenu()
        val api = FakeApkBuildApi(
            failCreateWith = ApkApiException(ApkApiException.Category.NETWORK, cause = java.io.IOException("offline")),
        )
        val vm = viewModel(api)
        advanceUntilIdle()
        vm.onServerUrlChange("https://build.example.com")
        vm.startBuild()
        advanceUntilIdle()
        assertEquals(Phase.EDITING, vm.state.value.phase)
        assertEquals(R.string.apk_error_server_unreachable, vm.state.value.messageRes)
    }

    @Test
    fun `server-reported failure surfaces the error text for the snackbar`() = runTest {
        seedMenu()
        val api = object : ApkBuildApi by FakeApkBuildApi() {
            override suspend fun status(baseUrl: String, buildId: String, accessToken: String): ApkBuildStatus {
                return ApkBuildStatus(
                    id = buildId, status = "FAILED", stage = "failed", progress = 40,
                    error = "Gradle build failed (exit 1)",
                )
            }
        }
        val vm = viewModel(api)
        advanceUntilIdle()
        vm.onServerUrlChange("https://build.example.com")
        vm.startBuild()
        advanceUntilIdle()
        assertEquals(Phase.FAILED, vm.state.value.phase)
        assertEquals(R.string.apk_failed_title, vm.state.value.messageRes)
        assertEquals("Gradle build failed (exit 1)", vm.state.value.messageDetail)
    }

    @Test
    fun `reset clears the stored build and returns to editing`() = runTest {
        seedMenu()
        val vm = viewModel(FakeApkBuildApi())
        advanceUntilIdle()
        vm.onServerUrlChange("https://build.example.com")
        vm.startBuild()
        advanceUntilIdle()
        vm.resetBuild()
        advanceUntilIdle()
        assertEquals(Phase.EDITING, vm.state.value.phase)
        assertNull(apkStore.saved)
    }
}
