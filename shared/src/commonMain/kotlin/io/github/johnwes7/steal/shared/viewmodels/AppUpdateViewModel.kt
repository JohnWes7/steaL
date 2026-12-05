package io.github.johnwes7.steal.shared.viewmodels

import androidx.datastore.core.IOException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.AppUpdate
import io.github.johnwes7.steal.shared.services.AppUpdateApi
import io.github.johnwes7.steal.shared.services.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * 启动时的自动检查更新：查到要提示的新版本就放进 [availableUpdate]，由入口弹窗。
 * The automatic update check at launch: a new version worth offering goes into [availableUpdate], and the entry
 * point shows the dialog.
 *
 * 平台入口持有一份（Android 是 `MainActivity`），每次冷启动查一次。和设置页的手动检查不同，这里什么都不出声，
 * 除非真有要提示的版本：本机开发版（版本号以 `-dev` 结尾）不查，检查失败、没有更新、用户忽略过的版本都不提示。
 * The platform entry point holds one (`MainActivity` on Android) and it checks once per cold start. Unlike the
 * manual check in Settings it stays silent unless there is a version to offer: local development builds (version
 * names ending in `-dev`) never check, and failures, no update and versions the user skipped are never offered.
 */
class AppUpdateViewModel(
    private val settingsRepository: SettingsRepository,
    private val appUpdateApi: AppUpdateApi,
    private val appVersionName: String,
) : ViewModel() {

    // MARK: - 对外状态 / Exposed state

    private val _availableUpdate = MutableStateFlow<AppUpdate?>(null)

    /**
     * 要提示用户的新版本；`null` 表示不弹窗（还没查完、没有要提示的，或用户已经关掉）。
     * The new version to offer the user; `null` means no dialog (still checking, nothing to offer, or dismissed).
     */
    val availableUpdate: StateFlow<AppUpdate?> = _availableUpdate.asStateFlow()

    /** 这个 ViewModel 是否已经开始过检查：一次冷启动只查一次。 */
    private var hasStartedCheck = false

    // MARK: - 界面调用 / Called by the UI

    /**
     * 第一次调用时在后台检查更新，之后再调什么都不做（重组、转屏都不会重复请求）。
     * Checks for updates in the background on the first call; later calls do nothing (recomposition and rotation
     * never repeat the request).
     */
    fun loadIfNeeded() {
        if (hasStartedCheck) {
            return
        }
        hasStartedCheck = true
        if (appVersionName.endsWith(DEV_VERSION_SUFFIX)) {
            return
        }
        viewModelScope.launch {
            updateAvailableUpdate()
        }
    }

    /**
     * 关掉弹窗（「稍后」「下载」、点外面、返回）：这次启动不再提示，下次启动还会。
     * Dismisses the dialog ("Later", "Download", a tap outside, back): no more offers this launch, but the next
     * launch offers it again.
     */
    fun dismissUpdate() {
        _availableUpdate.value = null
    }

    /**
     * 忽略正在提示的版本：马上关掉弹窗，并记下这个版本号，以后启动不再提示它（出了更新的版本会再提示）。
     * Skips the version being offered: closes the dialog at once and records the version, so later launches stop
     * offering it (a newer version is offered again).
     *
     * 保存失败只记日志：这次已经关掉，下次启动还会提示这个版本。
     * A failed save is only logged: the dialog is closed for now, and the next launch offers the version again.
     */
    fun skipUpdate() {
        val update = _availableUpdate.value
        if (update == null) {
            return
        }
        _availableUpdate.value = null
        viewModelScope.launch {
            try {
                settingsRepository.setSkippedUpdateVersion(update.versionName)
            } catch (error: IOException) {
                AppLog.appUpdate.e(error) { "保存忽略的版本失败 / Failed to save the skipped version" }
            }
        }
    }

    // MARK: - 请求 / Request

    /**
     * 查最新正式版，比当前新、又没被忽略时放进 [availableUpdate]；其他情况（包括失败）什么都不做。
     * Fetches the latest full release and puts it into [availableUpdate] when it is newer and not skipped; does
     * nothing otherwise, failures included.
     */
    private suspend fun updateAvailableUpdate() {
        // 1. 取最新正式版，失败只记日志
        //    Fetch the latest full release; a failure is only logged
        val latestRelease: AppUpdate?
        try {
            latestRelease = appUpdateApi.fetchLatestRelease()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.appUpdate.e(error) { "启动时检查更新失败 / Launch update check failed" }
            return
        }

        // 2. 没发布过或不比当前新：不提示
        //    Never released or not newer: nothing to offer
        if (latestRelease == null) {
            return
        }
        val isNewer = latestRelease.isNewerThan(appVersionName)
        if (!isNewer) {
            return
        }

        // 3. 用户忽略过这个版本：不提示（查完再读，拿到最新的设置）
        //    The user skipped this version: nothing to offer (read after fetching, for the latest settings)
        val settings = settingsRepository.settings.first()
        if (settings.skippedUpdateVersion == latestRelease.versionName) {
            return
        }

        _availableUpdate.value = latestRelease
    }

    private companion object {

        /**
         * 本机开发版版本号的后缀（Gradle 没传 `appVersionName` 时是 `0.0.1-dev`）。
         * The version suffix of local development builds (`0.0.1-dev` when Gradle gets no `appVersionName`).
         */
        const val DEV_VERSION_SUFFIX = "-dev"
    }
}
