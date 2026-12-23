package com.example.splashskipper.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.splashskipper.ui.DISCLOSURE_SECTIONS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SettingsRepositoryTest {
    private lateinit var tmpDir: File
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        tmpDir = Files.createTempDirectory("settings-repo-test").toFile()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        tmpDir.deleteRecursively()
    }

    private fun newStore(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(tmpDir, "test.preferences_pb") })

    @Test
    fun consentEffectiveOnlyForCurrentDisclosureVersion() {
        assertEquals(3, DISCLOSURE_VERSION)
        assertFalse(isConsentEffective(storedAccepted = false, storedVersion = 3))
        assertFalse(isConsentEffective(storedAccepted = true, storedVersion = 0))
        assertFalse(isConsentEffective(storedAccepted = true, storedVersion = 1))
        assertFalse(isConsentEffective(storedAccepted = true, storedVersion = 2))
        assertTrue(isConsentEffective(storedAccepted = true, storedVersion = 3))
        assertTrue(isConsentEffective(storedAccepted = true, storedVersion = 4))
        // Completed setup keeps its consent across version bumps (silently refreshed); a user who
        // never completed the wizard and never accepted is never consenting.
        assertTrue(isConsentEffective(storedAccepted = true, storedVersion = 1, setupCompleted = true))
        assertFalse(isConsentEffective(storedAccepted = false, storedVersion = 3, setupCompleted = true))
        assertFalse(isConsentEffective(storedAccepted = true, storedVersion = 2, setupCompleted = false))
        assertTrue(isConsentEffective(storedAccepted = true, storedVersion = 3, setupCompleted = false))
    }

    @Test
    fun disclosureTextExplainsLauncherLeaveSignalWithoutReadingLauncherContent() {
        val readInfo = DISCLOSURE_SECTIONS.first { it.heading == "会读取哪些信息" }.body
        assertTrue(readInfo.contains("默认桌面"))
        assertTrue(readInfo.contains("不会读取桌面"))
        assertTrue(readInfo.contains("不会读取桌面的任何界面内容"))
        // Round 8 D (disclosure version 3): accidental-jump guard reads only the foreground package.
        assertTrue(readInfo.contains("开启「误触保护」时，开屏期间会读取当前前台应用的包名（仅包名，不读取内容）"))
        val guardInfo = DISCLOSURE_SECTIONS.first { it.heading == "如何避免误点" }.body
        assertTrue(guardInfo.contains("误触保护"))
    }

    @Test
    fun outdatedConsentRequiresReconsentWhileKeepingWhitelistAndConfigs() = runBlocking {
        val store = newStore()
        store.edit { prefs ->
            prefs[booleanPreferencesKey("consent_accepted")] = true
            prefs[intPreferencesKey("consent_version")] = 1
            prefs[longPreferencesKey("consent_accepted_at_ms")] = 123L
            prefs[booleanPreferencesKey("master_enabled")] = true
            prefs[booleanPreferencesKey("onboarding_dismissed")] = true
            // Explicitly never completed the setup wizard: only this state requires re-consent
            // when the stored disclosure version is outdated (round 9 A).
            prefs[booleanPreferencesKey("setup_completed")] = false
            prefs[stringPreferencesKey("app_configs")] =
                """{"apps":{"com.example.a":{"selected":true,"autoClick":true,"everMatchedInPreview":true},"com.example.b":{"selected":false}}}"""
        }
        val repo = SettingsRepository(store, scope)
        val loaded = withTimeout(10_000L) { repo.state.first { it.consentVersion == 1 } }
        assertFalse("v1 consent must not count as effective consent", loaded.consentAccepted)
        assertTrue(loaded.consentOutdated)
        assertTrue(loaded.masterEnabled)
        assertEquals(setOf("com.example.a"), loaded.whitelist)
        assertTrue(loaded.configOf("com.example.a").autoClick)
        assertTrue(loaded.configOf("com.example.a").everMatchedInPreview)

        // Re-consent with the current version.
        assertTrue(repo.acceptConsent(DISCLOSURE_VERSION, 999L))
        val accepted = withTimeout(10_000L) { repo.state.first { it.consentAccepted } }
        assertEquals(DISCLOSURE_VERSION, accepted.consentVersion)
        assertEquals(999L, accepted.consentAcceptedAtMs)
        assertTrue(accepted.masterEnabled)
        assertFalse(accepted.onboardingDismissed)
        assertFalse(accepted.consentOutdated)
        // Whitelist and per-app configuration survive re-consent.
        assertEquals(setOf("com.example.a"), accepted.whitelist)
        assertTrue(accepted.configOf("com.example.a").autoClick)

        // Withdrawing clears the consent and master switch but keeps the whitelist.
        assertTrue(repo.withdrawConsent())
        val withdrawn = withTimeout(10_000L) { repo.state.first { !it.consentAccepted && it.consentVersion == 0 } }
        assertFalse(withdrawn.masterEnabled)
        assertFalse(withdrawn.consentOutdated)
        assertEquals(setOf("com.example.a"), withdrawn.whitelist)
    }

    // ---------------------------------------------------------------- Round 9 A setup wizard state

    @Test
    fun newInstallStartsWithSetupIncompleteAndCompletionPersists() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }
        assertFalse("fresh installs must start in the setup wizard", repo.state.value.setupCompleted)
        assertFalse(repo.state.value.consentAccepted)
        assertFalse(repo.state.value.consentOutdated)

        assertTrue(repo.acceptConsent(DISCLOSURE_VERSION, 100L))
        val accepted = withTimeout(10_000L) { repo.state.first { it.consentAccepted } }
        assertFalse("consent alone does not complete the wizard", accepted.setupCompleted)

        assertTrue(repo.setSetupCompleted(true))
        val done = withTimeout(10_000L) { repo.state.first { it.setupCompleted } }
        assertTrue(done.setupCompleted)
        assertTrue(done.consentAccepted)
        assertEquals(DISCLOSURE_VERSION, done.consentVersion)
        assertTrue(done.onboardingDismissed)
        assertTrue(done.serviceSetupAcknowledged)
        assertTrue(done.masterEnabled)
        assertFalse(done.consentOutdated)

        // A cold restart reads the persisted flag and opens straight to the home route.
        val reloaded = SettingsRepository(store, scope)
        withTimeout(10_000L) { reloaded.loaded.first { it } }
        assertTrue(reloaded.state.value.setupCompleted)
        assertTrue(reloaded.state.value.consentAccepted)
        assertTrue(store.data.first()[booleanPreferencesKey("setup_completed")] == true)
    }

    @Test
    fun legacyConsentUserIsMigratedToSetupCompletedAndConsentVersionIsSilentlyRefreshed() = runBlocking {
        val store = FakeDataStore()
        store.edit { prefs ->
            prefs[booleanPreferencesKey("consent_accepted")] = true
            prefs[intPreferencesKey("consent_version")] = 1
            prefs[longPreferencesKey("consent_accepted_at_ms")] = 123L
            prefs[booleanPreferencesKey("master_enabled")] = true
            prefs[stringPreferencesKey("app_configs")] =
                """{"apps":{"com.example.a":{"selected":true,"autoClick":true,"everMatchedInPreview":true}}}"""
        }
        val repo = SettingsRepository(store, scope)
        val loaded = withTimeout(10_000L) { repo.state.first { it.setupCompleted } }
        assertTrue("legacy accepted users must not see the wizard", loaded.setupCompleted)
        assertTrue(loaded.consentAccepted)
        assertEquals("outdated stored version is refreshed silently", DISCLOSURE_VERSION, loaded.consentVersion)
        assertFalse(loaded.consentOutdated)
        assertEquals(123L, loaded.consentAcceptedAtMs)
        assertTrue(loaded.masterEnabled)
        assertEquals(setOf("com.example.a"), loaded.whitelist)
        assertTrue(loaded.configOf("com.example.a").autoClick)

        // The migration is persisted, not only in memory.
        val persisted = store.data.first()
        assertEquals(true, persisted[booleanPreferencesKey("setup_completed")])
        assertEquals(DISCLOSURE_VERSION, persisted[intPreferencesKey("consent_version")])

        // A second cold start keeps the migrated state without requiring re-consent.
        val reloaded = SettingsRepository(FakeDataStore(persisted), scope)
        withTimeout(10_000L) { reloaded.loaded.first { it } }
        assertTrue(reloaded.state.value.setupCompleted)
        assertTrue(reloaded.state.value.consentAccepted)
        assertEquals(DISCLOSURE_VERSION, reloaded.state.value.consentVersion)
    }

    @Test
    fun legacyUserWhoNeverAcceptedRemainsSetupIncompleteAndCanBePrompted() = runBlocking {
        val store = FakeDataStore()
        store.edit { prefs ->
            prefs[booleanPreferencesKey("consent_accepted")] = false
            prefs[booleanPreferencesKey("onboarding_dismissed")] = true
        }
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }
        assertFalse(repo.state.value.setupCompleted)
        assertFalse(repo.state.value.consentAccepted)
        assertFalse(repo.state.value.consentOutdated)
        assertEquals(false, store.data.first()[booleanPreferencesKey("setup_completed")])
    }

    @Test
    fun setSetupCompletedFalseKeepsWhitelistAndCurrentConsentForRerunWizard() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }
        assertTrue(repo.acceptConsent(DISCLOSURE_VERSION, 50L))
        assertTrue(repo.setAppSelected("com.example.a", true))
        assertTrue(repo.setAppAutoClick("com.example.a", true))
        assertTrue(repo.setSetupCompleted(true))
        withTimeout(10_000L) { repo.state.first { it.setupCompleted && it.configOf("com.example.a").autoClick } }

        assertTrue(repo.setSetupCompleted(false))
        val rerun = withTimeout(10_000L) { repo.state.first { !it.setupCompleted } }
        assertFalse(rerun.setupCompleted)
        assertEquals("rerun wizard keeps whitelist", setOf("com.example.a"), rerun.whitelist)
        assertTrue(rerun.configOf("com.example.a").autoClick)
        assertTrue("current-version consent stays effective while rerunning", rerun.consentAccepted)
        assertEquals(DISCLOSURE_VERSION, rerun.consentVersion)
        assertFalse(rerun.consentOutdated)
    }

    @Test
    fun setAllSelectedAutoClickUpdatesOnlySelectedAppsAtomically() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }

        assertTrue(repo.setAppSelected("com.example.a", true))
        assertTrue(repo.setAppSelected("com.example.b", true))
        assertTrue(repo.addAppCustomText("com.example.a", "免广告") is CustomTextUpdateResult.Updated)
        assertTrue(repo.markPreviewMatched("com.example.a"))
        // Unselected app with a custom text must stay untouched (selected=false, autoClick=false).
        assertTrue(repo.addAppCustomText("com.example.c", "VIP") is CustomTextUpdateResult.Updated)
        withTimeout(10_000L) { repo.state.first { it.configOf("com.example.a").everMatchedInPreview } }

        val writesBeforeEnable = store.writeCount
        assertTrue(repo.setAllSelectedAutoClick(true))
        assertEquals("one atomic DataStore edit for all selected apps", writesBeforeEnable + 1, store.writeCount)
        val enabled = repo.state.value
        for (pkg in listOf("com.example.a", "com.example.b")) {
            val cfg = enabled.configOf(pkg)
            assertTrue("$pkg selected stays selected", cfg.selected)
            assertTrue("$pkg autoClick enabled", cfg.autoClick)
        }
        assertEquals("only selected count", 2, enabled.selectedCount)
        assertEquals(listOf("免广告"), enabled.configOf("com.example.a").customTexts)
        assertTrue(enabled.configOf("com.example.a").everMatchedInPreview)
        val c = enabled.configOf("com.example.c")
        assertFalse(c.selected)
        assertFalse(c.autoClick)
        assertEquals(listOf("VIP"), c.customTexts)

        val writesBeforeDisable = store.writeCount
        assertTrue(repo.setAllSelectedAutoClick(false))
        assertEquals(writesBeforeDisable + 1, store.writeCount)
        val disabled = repo.state.value
        for (pkg in listOf("com.example.a", "com.example.b")) {
            assertTrue(disabled.configOf(pkg).selected)
            assertFalse(disabled.configOf(pkg).autoClick)
        }
        assertTrue(disabled.configOf("com.example.a").everMatchedInPreview)
        assertEquals(listOf("免广告"), disabled.configOf("com.example.a").customTexts)
        assertEquals(listOf("VIP"), disabled.configOf("com.example.c").customTexts)

        // Failure returns false and leaves in-memory state and write counter untouched.
        assertTrue(repo.setAllSelectedAutoClick(true))
        val beforeFailure = repo.state.value
        store.failWrites = true
        val writesBeforeFailure = store.writeCount
        assertFalse(repo.setAllSelectedAutoClick(false))
        assertEquals(writesBeforeFailure, store.writeCount)
        assertEquals(beforeFailure, repo.state.value)
        store.failWrites = false
        assertTrue(repo.setAllSelectedAutoClick(false))
        assertFalse(repo.state.value.configOf("com.example.a").autoClick)
        assertTrue(repo.state.value.configOf("com.example.a").selected)
    }

    @Test
    fun writeMethodsReturnTrueAndUpdateState() = runBlocking {
        val repo = SettingsRepository(newStore(), scope)
        withTimeout(10_000L) { repo.loaded.first { it } }

        assertTrue(repo.setMasterEnabled(true))
        assertTrue(repo.setAppSelected("com.example.a", true))
        val selected = withTimeout(10_000L) { repo.state.first { it.whitelist.contains("com.example.a") } }
        assertTrue(selected.masterEnabled)
        assertFalse("newly selected apps start in preview mode", selected.configOf("com.example.a").autoClick)

        assertTrue(repo.setAppAutoClick("com.example.a", true))
        assertTrue(repo.markPreviewMatched("com.example.a"))
        val auto = withTimeout(10_000L) { repo.state.first { it.configOf("com.example.a").autoClick } }
        assertTrue(auto.configOf("com.example.a").everMatchedInPreview)

        assertTrue(repo.setOnboardingDismissed(true))
        assertTrue(repo.setServiceSetupAcknowledged(true))
        assertTrue(repo.recordRuleVersion("rules-test"))
        val meta = withTimeout(10_000L) { repo.state.first { it.ruleVersion == "rules-test" } }
        assertTrue(meta.onboardingDismissed)
        assertTrue(meta.serviceSetupAcknowledged)

        assertTrue(repo.clearAllSelections())
        val cleared = withTimeout(10_000L) { repo.state.first { it.whitelist.isEmpty() } }
        assertEquals("rules-test", cleared.ruleVersion)
    }

    // ---------------------------------------------------------------- 1.4 data-layer hardening

    @Test
    fun skipToastSettingDefaultsToTrueAndPersists() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }
        assertTrue(repo.state.value.skipToastEnabled)

        assertTrue(repo.setSkipToastEnabled(false))
        val off = withTimeout(10_000L) { repo.state.first { !it.skipToastEnabled } }
        assertFalse(off.skipToastEnabled)

        // A fresh repository reading the same DataStore sees the persisted false value.
        val reloadedRepo = SettingsRepository(store, scope)
        withTimeout(10_000L) { reloadedRepo.loaded.first { it } }
        assertFalse(reloadedRepo.state.value.skipToastEnabled)

        assertTrue(repo.setSkipToastEnabled(true))
        val on = withTimeout(10_000L) { repo.state.first { it.skipToastEnabled } }
        assertTrue(on.skipToastEnabled)
    }

    @Test
    fun persistenceFailureReturnsFalseAndKeepsPreviousState() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }

        assertTrue(repo.acceptConsent(DISCLOSURE_VERSION, 123L))
        val accepted = withTimeout(10_000L) { repo.state.first { it.consentAccepted } }
        assertTrue(accepted.masterEnabled)

        store.failWrites = true
        val writesBefore = store.writeCount
        assertFalse(repo.setMasterEnabled(false))
        assertFalse(repo.setAppSelected("com.example.a", true))
        assertFalse(repo.setAppAutoClick("com.example.a", true))
        assertFalse(repo.markPreviewMatched("com.example.a"))
        assertFalse(repo.withdrawConsent())
        assertFalse(repo.clearAllSelections())
        assertFalse(repo.acceptConsent(DISCLOSURE_VERSION, 999L))
        assertEquals(writesBefore, store.writeCount)

        // In-memory state is unchanged while writes fail.
        val state = repo.state.value
        assertTrue(state.consentAccepted)
        assertEquals(123L, state.consentAcceptedAtMs)
        assertTrue(state.masterEnabled)
        assertTrue(state.whitelist.isEmpty())

        // Recovery: the next write succeeds and updates state normally.
        store.failWrites = false
        assertTrue(repo.setMasterEnabled(false))
        val recovered = withTimeout(10_000L) { repo.state.first { !it.masterEnabled } }
        assertTrue(recovered.consentAccepted)
    }

    @Test
    fun concurrentPreviewMarkAndUiEditsDoNotOverwriteEachOther() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }

        val packages = (1..10).map { "com.example.app$it" }
        for (pkg in packages) {
            assertTrue(repo.setAppSelected(pkg, true))
            assertTrue(repo.setAppAutoClick(pkg, true))
        }
        withTimeout(10_000L) { repo.state.first { st -> packages.all { st.configOf(it).autoClick } } }

        // Engine thread marks preview matches (fire-and-forget) while the UI turns autoClick off.
        coroutineScope {
            for (pkg in packages) {
                repo.enqueueMarkPreviewMatched(pkg)
                launch(Dispatchers.Default) { assertTrue(repo.setAppAutoClick(pkg, false)) }
            }
        }
        val settled = withTimeout(10_000L) {
            repo.state.first { st ->
                packages.all { pkg ->
                    val cfg = st.configOf(pkg)
                    cfg.selected && cfg.everMatchedInPreview && !cfg.autoClick
                }
            }
        }
        for (pkg in packages) {
            val cfg = settled.configOf(pkg)
            assertTrue("$pkg selection must survive concurrent edits", cfg.selected)
            assertTrue("$pkg preview marker must survive concurrent edits", cfg.everMatchedInPreview)
            assertFalse("$pkg autoClick must be off", cfg.autoClick)
        }
        // No selection toggled off and no preview flag lost: all edits read-modify-write inside edit {}.
        assertEquals(packages.toSet(), settled.whitelist)
        // Give any late continuation a chance to (incorrectly) overwrite state with a stale snapshot.
        Thread.sleep(100)
        for (pkg in packages) {
            val cfg = repo.state.value.configOf(pkg)
            assertTrue(cfg.selected)
            assertTrue(cfg.everMatchedInPreview)
            assertFalse(cfg.autoClick)
        }
    }

    // ---------------------------------------------------------------- 4.B custom recognition texts

    @Test
    fun customTextsPersistPerAppRejectInvalidInputAndSurviveOtherEdits() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }

        val pkgA = "com.example.a"
        val pkgB = "com.example.b"
        assertTrue(repo.setAppSelected(pkgA, true))
        withTimeout(10_000L) { repo.state.first { it.whitelist.contains(pkgA) } }

        // Trimmed text is stored; an empty list is equivalent to "not set".
        assertEquals(CustomTextUpdateResult.Updated(listOf("免广告")), repo.addAppCustomText(pkgA, "  免广告  "))
        assertEquals(listOf("免广告"), repo.state.value.configOf(pkgA).customTexts)
        assertTrue(repo.state.value.configOf(pkgB).customTexts.isEmpty())

        // Normalized duplicate is rejected without changing state.
        assertEquals(
            CustomTextUpdateResult.Rejected(CustomTextError.DUPLICATE),
            repo.addAppCustomText(pkgA, "免广告 ")
        )
        assertEquals(listOf("免广告"), repo.state.value.configOf(pkgA).customTexts)

        // Add up to the 5-entry cap.
        assertEquals(CustomTextUpdateResult.Updated(listOf("免广告", "VIP")), repo.addAppCustomText(pkgA, "VIP"))
        assertEquals(
            CustomTextUpdateResult.Rejected(CustomTextError.DUPLICATE),
            repo.addAppCustomText(pkgA, "ｖｉｐ")
        )
        for (i in 3..5) {
            val r = repo.addAppCustomText(pkgA, "文案$i")
            assertTrue(r is CustomTextUpdateResult.Updated)
        }
        assertEquals(listOf("免广告", "VIP", "文案3", "文案4", "文案5"), repo.state.value.configOf(pkgA).customTexts)
        assertEquals(
            CustomTextUpdateResult.Rejected(CustomTextError.TOO_MANY),
            repo.addAppCustomText(pkgA, "文案6")
        )

        // Invalid input for another app: blank / overlong / control characters are rejected.
        assertEquals(CustomTextUpdateResult.Rejected(CustomTextError.BLANK), repo.addAppCustomText(pkgB, "   "))
        assertEquals(
            CustomTextUpdateResult.Rejected(CustomTextError.TOO_LONG),
            repo.addAppCustomText(pkgB, "a".repeat(17))
        )
        assertEquals(
            CustomTextUpdateResult.Rejected(CustomTextError.CONTROL_CHARS),
            repo.addAppCustomText(pkgB, "免\t广告")
        )
        assertTrue(repo.state.value.configOf(pkgB).customTexts.isEmpty())
        // Exactly 16 characters is accepted for app B.
        assertEquals(CustomTextUpdateResult.Updated(listOf("b".repeat(16))), repo.addAppCustomText(pkgB, "b".repeat(16)))

        // Other settings edits preserve the stored custom texts.
        assertTrue(repo.setAppAutoClick(pkgA, true))
        assertTrue(repo.markPreviewMatched(pkgA))
        val updated = withTimeout(10_000L) { repo.state.first { it.configOf(pkgA).autoClick } }
        assertEquals(listOf("免广告", "VIP", "文案3", "文案4", "文案5"), updated.configOf(pkgA).customTexts)
        assertEquals(listOf("b".repeat(16)), updated.configOf(pkgB).customTexts)

        // Removal is persisted; unknown texts are a no-op.
        assertEquals(CustomTextUpdateResult.Updated(listOf("免广告", "文案3", "文案4", "文案5")), repo.removeAppCustomText(pkgA, "VIP"))
        assertEquals(listOf("免广告", "文案3", "文案4", "文案5"), repo.state.value.configOf(pkgA).customTexts)
        assertEquals(CustomTextUpdateResult.Updated(listOf("免广告", "文案3", "文案4", "文案5")), repo.removeAppCustomText(pkgA, "不存在"))
        // Removing every text returns to the equivalent "not set" state.
        for (text in listOf("免广告", "文案3", "文案4", "文案5")) {
            assertTrue(repo.removeAppCustomText(pkgA, text) is CustomTextUpdateResult.Updated)
        }
        assertTrue(repo.state.value.configOf(pkgA).customTexts.isEmpty())

        // Adding a custom text introduces a new weak literal, so the preview confirmation marker
        // is reset and the next weak match must be previewed again before auto click.
        assertTrue(repo.markPreviewMatched(pkgA))
        withTimeout(10_000L) { repo.state.first { it.configOf(pkgA).everMatchedInPreview } }
        assertTrue(repo.addAppCustomText(pkgA, "限时免广告") is CustomTextUpdateResult.Updated)
        assertFalse(repo.state.value.configOf(pkgA).everMatchedInPreview)

        // A fresh repository reading the same DataStore sees the persisted values.
        val reloaded = SettingsRepository(store, scope)
        withTimeout(10_000L) { reloaded.loaded.first { it } }
        assertEquals(listOf("限时免广告"), reloaded.state.value.configOf(pkgA).customTexts)
        assertFalse(reloaded.state.value.configOf(pkgA).everMatchedInPreview)
        assertEquals(listOf("b".repeat(16)), reloaded.state.value.configOf(pkgB).customTexts)
    }

    @Test
    fun customTextWriteFailureKeepsPreviousStateAndStoredValuesAreSanitizedOnLoad() = runBlocking {
        val pkg = "com.example.a"
        val store = FakeDataStore()
        store.edit { prefs ->
            prefs[stringPreferencesKey("app_configs")] =
                """{"apps":{"$pkg":{"selected":true,"autoClick":false,"everMatchedInPreview":false,"customTexts":["  免广告  ","","${"a".repeat(17)}","坏\n文案","VIP","ｖｉｐ","x1","x2","x3","x4","x5"]}}}"""
        }
        val repo = SettingsRepository(store, scope)
        val loaded = withTimeout(10_000L) { repo.state.first { it.configOf(pkg).customTexts.isNotEmpty() } }
        // Trimmed, control/overlong/blank removed, normalized duplicate dropped, capped at 5.
        assertEquals(listOf("免广告", "VIP", "x1", "x2", "x3"), loaded.configOf(pkg).customTexts)
        assertTrue(loaded.configOf(pkg).selected)

        store.failWrites = true
        assertEquals(CustomTextUpdateResult.SaveFailed, repo.addAppCustomText(pkg, "新文案"))
        assertEquals(CustomTextUpdateResult.SaveFailed, repo.removeAppCustomText(pkg, "VIP"))
        assertEquals(listOf("免广告", "VIP", "x1", "x2", "x3"), repo.state.value.configOf(pkg).customTexts)

        store.failWrites = false
        assertEquals(CustomTextUpdateResult.Updated(listOf("免广告", "VIP", "x2", "x3")), repo.removeAppCustomText(pkg, "x1"))
        assertEquals(listOf("免广告", "VIP", "x2", "x3"), repo.state.value.configOf(pkg).customTexts)
        assertEquals(CustomTextUpdateResult.Updated(listOf("免广告", "VIP", "x2", "x3", "新文案")), repo.addAppCustomText(pkg, "新文案"))
    }

    // ---------------------------------------------------------------- Round 8 C/D settings

    @Test
    fun keepAliveAndAccidentalJumpSettingsDefaultsAndPersistence() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }
        assertTrue(repo.state.value.keepAliveNotificationEnabled)
        assertFalse(repo.state.value.accidentalJumpGuardEnabled)

        assertTrue(repo.setKeepAliveNotificationEnabled(false))
        assertTrue(repo.setAccidentalJumpGuardEnabled(true))
        val updated = withTimeout(10_000L) {
            repo.state.first { !it.keepAliveNotificationEnabled && it.accidentalJumpGuardEnabled }
        }
        assertFalse(updated.keepAliveNotificationEnabled)
        assertTrue(updated.accidentalJumpGuardEnabled)

        // A fresh repository reading the same DataStore sees the persisted values.
        val reloaded = SettingsRepository(store, scope)
        withTimeout(10_000L) { reloaded.loaded.first { it } }
        assertFalse(reloaded.state.value.keepAliveNotificationEnabled)
        assertTrue(reloaded.state.value.accidentalJumpGuardEnabled)

        // Write failure keeps previous state and returns false.
        store.failWrites = true
        assertFalse(repo.setKeepAliveNotificationEnabled(true))
        assertFalse(repo.setAccidentalJumpGuardEnabled(false))
        assertFalse(repo.state.value.keepAliveNotificationEnabled)
        assertTrue(repo.state.value.accidentalJumpGuardEnabled)
        store.failWrites = false
        assertTrue(repo.setKeepAliveNotificationEnabled(true))
        assertTrue(repo.setAccidentalJumpGuardEnabled(false))
        val restored = withTimeout(10_000L) {
            repo.state.first { it.keepAliveNotificationEnabled && !it.accidentalJumpGuardEnabled }
        }
        assertTrue(restored.keepAliveNotificationEnabled)
        assertFalse(restored.accidentalJumpGuardEnabled)
    }

    // ---------------------------------------------------------------- C per-app weak text switch

    @Test
    fun allowWeakTextSettingPersistsAndEnablingResetsPreviewMarker() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }
        assertFalse(repo.state.value.configOf("com.example.a").allowWeakText)

        assertTrue(repo.setAppSelected("com.example.a", true))
        assertTrue(repo.markPreviewMatched("com.example.a"))
        withTimeout(10_000L) { repo.state.first { it.configOf("com.example.a").everMatchedInPreview } }

        // Enabling resets the weak-rule preview marker for that app.
        assertTrue(repo.setAppAllowWeakText("com.example.a", true))
        val enabled = withTimeout(10_000L) { repo.state.first { it.configOf("com.example.a").allowWeakText } }
        assertFalse(enabled.configOf("com.example.a").everMatchedInPreview)
        assertTrue(enabled.configOf("com.example.a").selected)

        // Reloading from the same DataStore keeps the switch.
        val reloaded = SettingsRepository(store, scope)
        withTimeout(10_000L) { reloaded.loaded.first { it } }
        assertTrue(reloaded.state.value.configOf("com.example.a").allowWeakText)

        // Disabling keeps the preview marker.
        assertTrue(repo.markPreviewMatched("com.example.a"))
        withTimeout(10_000L) { repo.state.first { it.configOf("com.example.a").everMatchedInPreview } }
        assertTrue(repo.setAppAllowWeakText("com.example.a", false))
        val disabled = withTimeout(10_000L) { repo.state.first { !it.configOf("com.example.a").allowWeakText } }
        assertTrue(disabled.configOf("com.example.a").everMatchedInPreview)

        // Write failure returns false and keeps the previous state.
        store.failWrites = true
        assertFalse(repo.setAppAllowWeakText("com.example.a", true))
        assertFalse(repo.state.value.configOf("com.example.a").allowWeakText)
        store.failWrites = false
        assertTrue(repo.setAppAllowWeakText("com.example.a", true))
        val reEnabled = withTimeout(10_000L) { repo.state.first { it.configOf("com.example.a").allowWeakText } }
        assertTrue(reEnabled.configOf("com.example.a").allowWeakText)
    }

    // ---------------------------------------------------------------- 5.A settings backup import

    @Test
    fun importSettingsAppliesBackupAtomicallyResetsPreviewAndPreservesConsentAndRecords() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        val recordsRepo = RecordsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }

        // Existing environment: consent, onboarding acknowledgements, old app configs, a record.
        assertTrue(repo.acceptConsent(DISCLOSURE_VERSION, 111L))
        assertTrue(repo.setServiceSetupAcknowledged(true))
        assertTrue(repo.setMasterEnabled(true))
        assertTrue(repo.setAppSelected("com.example.old", true))
        assertTrue(repo.setAppAutoClick("com.example.old", true))
        assertTrue(repo.markPreviewMatched("com.example.old"))
        recordsRepo.addRecord(
            SkipRecord(
                id = 1L,
                timestampMs = 1_735_000_000_000L,
                packageName = "com.example.old",
                result = RecordResult.CLICK_VERIFIED_GONE
            )
        )
        withTimeout(10_000L) { recordsRepo.state.first { it.records.any { it.id == 1L } } }

        val backupJson = SettingsBackup.toJson(
            AppSettings(
                masterEnabled = false,
                skipToastEnabled = false,
                apps = mapOf(
                    "com.example.a" to AppConfig(
                        selected = true,
                        autoClick = true,
                        everMatchedInPreview = true,
                        customTexts = listOf("  免广告  ")
                    ),
                    "com.example.b" to AppConfig(
                        selected = false,
                        autoClick = false,
                        everMatchedInPreview = true,
                        customTexts = listOf("VIP")
                    ),
                    "com.example.gone" to AppConfig(
                        selected = true,
                        autoClick = false,
                        everMatchedInPreview = false,
                        customTexts = emptyList()
                    )
                )
            )
        )
        val parsed = SettingsBackup.parse(backupJson)
        assertTrue(parsed is BackupParseResult.Valid)
        val backup = (parsed as BackupParseResult.Valid).backup

        assertTrue(repo.importSettings(backup))
        val state = withTimeout(10_000L) {
            repo.state.first { it.configOf("com.example.a").selected && !it.masterEnabled }
        }
        // Imported selection/settings replace the old apps map.
        assertFalse(state.masterEnabled)
        assertFalse(state.skipToastEnabled)
        assertEquals(setOf("com.example.a", "com.example.b", "com.example.gone"), state.apps.keys)
        assertFalse(state.apps.containsKey("com.example.old"))
        val a = state.configOf("com.example.a")
        assertTrue(a.selected)
        assertTrue(a.autoClick)
        assertFalse("preview marker must be reset on import", a.everMatchedInPreview)
        assertEquals(listOf("免广告"), a.customTexts)
        val b = state.configOf("com.example.b")
        assertFalse(b.selected)
        assertFalse(b.everMatchedInPreview)
        assertEquals(listOf("VIP"), b.customTexts)
        val gone = state.configOf("com.example.gone")
        assertTrue(gone.selected)
        assertFalse(gone.everMatchedInPreview)

        // Consent state and onboarding flags are untouched by import.
        assertTrue(state.consentAccepted)
        assertEquals(DISCLOSURE_VERSION, state.consentVersion)
        assertEquals(111L, state.consentAcceptedAtMs)
        assertTrue(state.serviceSetupAcknowledged)

        // Records are untouched by import.
        val recordsState = withTimeout(10_000L) { recordsRepo.state.first { it.records.any { it.id == 1L } } }
        assertEquals(1, recordsState.records.size)
        assertEquals("com.example.old", recordsState.records[0].packageName)
        assertEquals(RecordResult.CLICK_VERIFIED_GONE, recordsState.records[0].result)

        // Repository defensively resets everMatchedInPreview even for a manually built backup.
        val manual = SettingsBackupData(
            masterEnabled = true,
            skipToastEnabled = true,
            apps = mapOf(
                "com.example.c" to AppConfig(
                    selected = true,
                    autoClick = true,
                    everMatchedInPreview = true,
                    customTexts = listOf("免广告")
                )
            )
        )
        assertTrue(repo.importSettings(manual))
        val state2 = withTimeout(10_000L) { repo.state.first { it.configOf("com.example.c").selected } }
        assertTrue(state2.masterEnabled)
        assertTrue(state2.skipToastEnabled)
        assertFalse(state2.configOf("com.example.c").everMatchedInPreview)
        assertTrue(state2.consentAccepted)
        assertEquals(111L, state2.consentAcceptedAtMs)
        assertTrue(state2.serviceSetupAcknowledged)
    }

    @Test
    fun importSettingsWriteFailureKeepsPreviousState() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }
        assertTrue(repo.acceptConsent(DISCLOSURE_VERSION, 5L))
        assertTrue(repo.setMasterEnabled(true))
        assertTrue(repo.setSkipToastEnabled(false))
        assertTrue(repo.setAppSelected("com.example.a", true))
        withTimeout(10_000L) { repo.state.first { it.whitelist.contains("com.example.a") } }

        val backup = SettingsBackupData(
            masterEnabled = false,
            skipToastEnabled = true,
            apps = mapOf("com.example.b" to AppConfig(selected = true, autoClick = true))
        )
        store.failWrites = true
        assertFalse(repo.importSettings(backup))
        val unchanged = repo.state.value
        assertTrue(unchanged.masterEnabled)
        assertFalse(unchanged.skipToastEnabled)
        assertEquals(setOf("com.example.a"), unchanged.whitelist)
        assertFalse(unchanged.apps.containsKey("com.example.b"))
        assertTrue(unchanged.consentAccepted)

        store.failWrites = false
        assertTrue(repo.importSettings(backup))
        val updated = withTimeout(10_000L) { repo.state.first { it.configOf("com.example.b").selected } }
        assertFalse(updated.masterEnabled)
        assertTrue(updated.skipToastEnabled)
        assertEquals(setOf("com.example.b"), updated.whitelist)
        assertTrue(updated.consentAccepted)
        assertEquals(5L, updated.consentAcceptedAtMs)
    }

    // ---------------------------------------------------------------- 5.C batch app operations

    @Test
    fun batchOperationsSelectAllPreviewDisableAutoClickAndClearAtomically() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }

        // appA: selected + auto + preview marker + custom text.
        assertTrue(repo.setAppSelected("com.example.a", true))
        assertTrue(repo.setAppAutoClick("com.example.a", true))
        assertTrue(repo.addAppCustomText("com.example.a", "免广告") is CustomTextUpdateResult.Updated)
        assertTrue(repo.markPreviewMatched("com.example.a"))
        withTimeout(10_000L) {
            repo.state.first { it.configOf("com.example.a").everMatchedInPreview && it.configOf("com.example.a").autoClick }
        }
        // appB: unselected, custom text only.
        assertTrue(repo.addAppCustomText("com.example.b", "VIP") is CustomTextUpdateResult.Updated)
        // appD: selected + auto, but not part of the launchable package list passed below.
        assertTrue(repo.setAppSelected("com.example.d", true))
        assertTrue(repo.setAppAutoClick("com.example.d", true))
        withTimeout(10_000L) { repo.state.first { it.configOf("com.example.d").autoClick } }

        // 全选（仅识别）: one atomic write for all listed packages; appD stays untouched.
        val writesBeforeSelectAll = store.writeCount
        assertTrue(repo.selectAllForPreview(listOf("com.example.a", "com.example.b", "com.example.c")))
        assertEquals(writesBeforeSelectAll + 1, store.writeCount)
        val afterSelectAll = repo.state.value
        for (pkg in listOf("com.example.a", "com.example.b", "com.example.c")) {
            val cfg = afterSelectAll.configOf(pkg)
            assertTrue("$pkg should be selected", cfg.selected)
            assertFalse("$pkg should be preview only", cfg.autoClick)
        }
        assertTrue("existing preview marker is preserved", afterSelectAll.configOf("com.example.a").everMatchedInPreview)
        assertEquals(listOf("免广告"), afterSelectAll.configOf("com.example.a").customTexts)
        assertEquals(listOf("VIP"), afterSelectAll.configOf("com.example.b").customTexts)
        assertTrue(afterSelectAll.configOf("com.example.c").customTexts.isEmpty())
        assertFalse(afterSelectAll.configOf("com.example.b").everMatchedInPreview)
        assertTrue("packages not in the list are untouched", afterSelectAll.configOf("com.example.d").selected)
        assertTrue("packages not in the list keep autoClick", afterSelectAll.configOf("com.example.d").autoClick)

        // Prepare several selected apps in auto mode, then 全部设为仅识别.
        assertTrue(repo.setAppAutoClick("com.example.a", true))
        assertTrue(repo.setAppAutoClick("com.example.b", true))
        assertTrue(repo.setAppSelected("com.example.e", true))
        assertTrue(repo.setAppAutoClick("com.example.e", true))
        assertTrue(repo.markPreviewMatched("com.example.e"))
        withTimeout(10_000L) {
            repo.state.first { it.configOf("com.example.e").everMatchedInPreview && it.configOf("com.example.a").autoClick }
        }
        val writesBeforeDisable = store.writeCount
        assertTrue(repo.disableAllAutoClick())
        assertEquals(writesBeforeDisable + 1, store.writeCount)
        val disabled = repo.state.value
        for (pkg in listOf("com.example.a", "com.example.b", "com.example.c", "com.example.d", "com.example.e")) {
            val cfg = disabled.configOf(pkg)
            assertTrue("$pkg stays selected", cfg.selected)
            assertFalse("$pkg autoClick switched off", cfg.autoClick)
        }
        assertTrue("preview marker preserved by 全部设为仅识别", disabled.configOf("com.example.a").everMatchedInPreview)
        assertTrue(disabled.configOf("com.example.e").everMatchedInPreview)
        assertEquals(listOf("免广告"), disabled.configOf("com.example.a").customTexts)
        assertEquals(listOf("VIP"), disabled.configOf("com.example.b").customTexts)

        // 清空选择: one atomic write; selection/autoClick cleared, preview markers/custom texts kept.
        val writesBeforeClear = store.writeCount
        assertTrue(repo.clearAllSelections())
        assertEquals(writesBeforeClear + 1, store.writeCount)
        val cleared = repo.state.value
        assertTrue(cleared.whitelist.isEmpty())
        for (pkg in listOf("com.example.a", "com.example.b", "com.example.c", "com.example.d", "com.example.e")) {
            val cfg = cleared.configOf(pkg)
            assertFalse(cfg.selected)
            assertFalse(cfg.autoClick)
        }
        assertTrue(cleared.configOf("com.example.a").everMatchedInPreview)
        assertEquals(listOf("免广告"), cleared.configOf("com.example.a").customTexts)
        assertEquals(listOf("VIP"), cleared.configOf("com.example.b").customTexts)
    }

    @Test
    fun batchOperationWriteFailureReturnsFalseAndKeepsPreviousState() = runBlocking {
        val store = FakeDataStore()
        val repo = SettingsRepository(store, scope)
        withTimeout(10_000L) { repo.loaded.first { it } }
        assertTrue(repo.setAppSelected("com.example.a", true))
        assertTrue(repo.setAppAutoClick("com.example.a", true))
        withTimeout(10_000L) { repo.state.first { it.configOf("com.example.a").autoClick } }

        store.failWrites = true
        val before = repo.state.value
        assertFalse(repo.selectAllForPreview(listOf("com.example.a", "com.example.b")))
        assertFalse(repo.disableAllAutoClick())
        assertFalse(repo.clearAllSelections())
        assertEquals("failed batch writes must not change state", before, repo.state.value)
        assertFalse(repo.state.value.apps.containsKey("com.example.b"))
        assertTrue(repo.state.value.configOf("com.example.a").autoClick)
        assertTrue(repo.state.value.configOf("com.example.a").selected)

        store.failWrites = false
        assertTrue(repo.disableAllAutoClick())
        assertFalse(repo.state.value.configOf("com.example.a").autoClick)
        assertTrue(repo.state.value.configOf("com.example.a").selected)
    }
}
