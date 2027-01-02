package com.example.data.prefs

import android.content.Context
import com.example.core.SecretBox
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "qinghe_prefs")

data class UserPrefsSnapshot(
    val defaultAccountId: String = "",
    val defaultExpenseCategoryId: String = "",
    val defaultIncomeCategoryId: String = "",
    val currencySymbol: String = "¥",
    val budgetAlertsEnabled: Boolean = true,
    val notificationCaptureEnabled: Boolean = false,
    val smsCaptureEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val darkThemeMode: String = "system", // system / light / dark
    val parsingRulesJson: String = "",
    val launchToAddMode: Boolean = false,
    val billingCycleStartDay: Int = 1,
    val webdavUrl: String = "",
    val webdavUsername: String = "",
    val webdavPassword: String = "",
    val lastAutoSnapshotDate: String = "",
    val hideAmounts: Boolean = false,
    val ocrMode: String = "offline_mlkit", // offline_mlkit / manual_only
)

class UserPreferences(private val context: Context) {
    private object Keys {
        val DEFAULT_ACCOUNT_ID = stringPreferencesKey("default_account_id")
        val DEFAULT_EXPENSE_CATEGORY_ID = stringPreferencesKey("default_expense_category_id")
        val DEFAULT_INCOME_CATEGORY_ID = stringPreferencesKey("default_income_category_id")
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val BUDGET_ALERTS_ENABLED = booleanPreferencesKey("budget_alerts_enabled")
        val NOTIFICATION_CAPTURE_ENABLED = booleanPreferencesKey("notification_capture_enabled")
        val SMS_CAPTURE_ENABLED = booleanPreferencesKey("sms_capture_enabled")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val DARK_THEME_MODE = stringPreferencesKey("dark_theme_mode")
        val PARSING_RULES_JSON = stringPreferencesKey("parsing_rules_json")
        val ALERTED_BUDGET_KEYS = stringPreferencesKey("alerted_budget_keys")
        val LAUNCH_TO_ADD_MODE = booleanPreferencesKey("launch_to_add_mode")
        val BILLING_CYCLE_START_DAY = intPreferencesKey("billing_cycle_start_day")
        val WEBDAV_URL = stringPreferencesKey("webdav_url")
        val WEBDAV_USERNAME = stringPreferencesKey("webdav_username")
        val WEBDAV_PASSWORD = stringPreferencesKey("webdav_password")
        val LAST_AUTO_SNAPSHOT_DATE = stringPreferencesKey("last_auto_snapshot_date")
        val HIDE_AMOUNTS = booleanPreferencesKey("hide_amounts")
        val OCR_MODE = stringPreferencesKey("ocr_mode")
    }

    val prefsFlow: Flow<UserPrefsSnapshot> = context.dataStore.data.map { prefs ->
        UserPrefsSnapshot(
            defaultAccountId = prefs[Keys.DEFAULT_ACCOUNT_ID] ?: "",
            defaultExpenseCategoryId = prefs[Keys.DEFAULT_EXPENSE_CATEGORY_ID] ?: "",
            defaultIncomeCategoryId = prefs[Keys.DEFAULT_INCOME_CATEGORY_ID] ?: "",
            currencySymbol = prefs[Keys.CURRENCY_SYMBOL] ?: "¥",
            budgetAlertsEnabled = prefs[Keys.BUDGET_ALERTS_ENABLED] ?: true,
            notificationCaptureEnabled = prefs[Keys.NOTIFICATION_CAPTURE_ENABLED] ?: false,
            smsCaptureEnabled = prefs[Keys.SMS_CAPTURE_ENABLED] ?: false,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            pinSalt = prefs[Keys.PIN_SALT] ?: "",
            darkThemeMode = prefs[Keys.DARK_THEME_MODE] ?: "system",
            parsingRulesJson = prefs[Keys.PARSING_RULES_JSON] ?: "",
            launchToAddMode = prefs[Keys.LAUNCH_TO_ADD_MODE] ?: false,
            billingCycleStartDay = (prefs[Keys.BILLING_CYCLE_START_DAY] ?: 1).coerceIn(1, 28),
            webdavUrl = prefs[Keys.WEBDAV_URL] ?: "",
            webdavUsername = prefs[Keys.WEBDAV_USERNAME] ?: "",
            webdavPassword = SecretBox.decrypt(prefs[Keys.WEBDAV_PASSWORD] ?: ""),
            lastAutoSnapshotDate = prefs[Keys.LAST_AUTO_SNAPSHOT_DATE] ?: "",
            hideAmounts = prefs[Keys.HIDE_AMOUNTS] ?: false,
            ocrMode = prefs[Keys.OCR_MODE] ?: "offline_mlkit",
        )
    }

    suspend fun getSnapshot(): UserPrefsSnapshot = prefsFlow.first()

    suspend fun setDefaultAccountId(id: String) {
        context.dataStore.edit { it[Keys.DEFAULT_ACCOUNT_ID] = id }
    }

    suspend fun setDefaultExpenseCategoryId(id: String) {
        context.dataStore.edit { it[Keys.DEFAULT_EXPENSE_CATEGORY_ID] = id }
    }

    suspend fun setDefaultIncomeCategoryId(id: String) {
        context.dataStore.edit { it[Keys.DEFAULT_INCOME_CATEGORY_ID] = id }
    }

    suspend fun setCurrencySymbol(symbol: String) {
        context.dataStore.edit { it[Keys.CURRENCY_SYMBOL] = symbol }
    }

    suspend fun setBudgetAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BUDGET_ALERTS_ENABLED] = enabled }
    }

    suspend fun setNotificationCaptureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATION_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setSmsCaptureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SMS_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setAppLock(enabled: Boolean, biometric: Boolean, pinHash: String, pinSalt: String) {
        context.dataStore.edit {
            it[Keys.APP_LOCK_ENABLED] = enabled
            it[Keys.BIOMETRIC_ENABLED] = biometric
            it[Keys.PIN_HASH] = pinHash
            it[Keys.PIN_SALT] = pinSalt
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun disableAppLock() {
        context.dataStore.edit {
            it[Keys.APP_LOCK_ENABLED] = false
            it[Keys.BIOMETRIC_ENABLED] = false
            it[Keys.PIN_HASH] = ""
            it[Keys.PIN_SALT] = ""
        }
    }

    suspend fun setDarkThemeMode(mode: String) {
        context.dataStore.edit { it[Keys.DARK_THEME_MODE] = mode }
    }

    suspend fun setParsingRulesJson(json: String) {
        context.dataStore.edit { it[Keys.PARSING_RULES_JSON] = json }
    }

    suspend fun setLaunchToAddMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LAUNCH_TO_ADD_MODE] = enabled }
    }

    suspend fun setBillingCycleStartDay(day: Int) {
        context.dataStore.edit { it[Keys.BILLING_CYCLE_START_DAY] = day.coerceIn(1, 28) }
    }

    suspend fun setWebdavConfig(url: String, username: String, password: String) {
        context.dataStore.edit {
            it[Keys.WEBDAV_URL] = url.trim()
            it[Keys.WEBDAV_USERNAME] = username.trim()
            it[Keys.WEBDAV_PASSWORD] = SecretBox.encrypt(password)
        }
    }

    suspend fun setLastAutoSnapshotDate(dateStr: String) {
        context.dataStore.edit { it[Keys.LAST_AUTO_SNAPSHOT_DATE] = dateStr }
    }

    suspend fun setHideAmounts(hidden: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_AMOUNTS] = hidden }
    }

    suspend fun setOcrMode(mode: String) {
        context.dataStore.edit { it[Keys.OCR_MODE] = mode }
    }

    suspend fun hasAlertedBudgetKey(key: String): Boolean {
        val raw = context.dataStore.data.first()[Keys.ALERTED_BUDGET_KEYS] ?: ""
        return raw.split("|").contains(key)
    }

    suspend fun markAlertedBudgetKey(key: String) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.ALERTED_BUDGET_KEYS] ?: "")
                .split("|")
                .filter { it.isNotBlank() }
                .toMutableSet()
            current.add(key)
            // Keep bounded size
            val trimmed = current.toList().takeLast(60)
            prefs[Keys.ALERTED_BUDGET_KEYS] = trimmed.joinToString("|")
        }
    }
}
