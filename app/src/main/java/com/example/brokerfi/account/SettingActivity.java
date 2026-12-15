package com.example.brokerfi.account;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.os.LocaleListCompat;

import com.example.brokerfi.common.ui.AppToast;
import com.example.brokerfi.R;

import java.util.Locale;

/**
 * 应用设置页：语言、主题、通知、免责声明、版本。
 * 主题目前只保存选择，实际 UI 后续再实现。
 */
public class SettingActivity extends AppCompatActivity {

    private static final String PREFS_SETTINGS = "app_settings";
    private static final String KEY_NOTIFY = "notify_new_messages";
    private static final String KEY_THEME = "theme_mode";

    private TextView languageValue;
    private TextView themeValue;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_setting);

        findViewById(R.id.setting_back).setOnClickListener(v -> finish());

        languageValue = findViewById(R.id.setting_language_value);
        themeValue = findViewById(R.id.setting_theme_value);
        updateLanguageValue();
        updateThemeValue();

        findViewById(R.id.setting_language).setOnClickListener(v -> showLanguageDialog());
        findViewById(R.id.setting_theme).setOnClickListener(v -> showThemeDialog());

        findViewById(R.id.setting_disclaimer).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle(R.string.main_title)
                        .setMessage(R.string.main_disclaimer_full)
                        .setPositiveButton(R.string.main_button_confirm, null)
                        .show());

        SwitchCompat notifySwitch = findViewById(R.id.setting_notify_switch);
        boolean enabled = prefs().getBoolean(KEY_NOTIFY, true);
        notifySwitch.setChecked(enabled);
        notifySwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                prefs().edit().putBoolean(KEY_NOTIFY, isChecked).apply());

        TextView version = findViewById(R.id.setting_version);
        try {
            String versionName = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
            version.setText(getString(R.string.setting_version_format, versionName));
        } catch (Exception e) {
            version.setText("BrokerChain Wallet");
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS_SETTINGS, MODE_PRIVATE);
    }

    private String currentLanguage() {
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        if (locales.isEmpty()) {
            return "";
        }
        Locale locale = locales.get(0);
        return locale == null ? "" : locale.getLanguage();
    }

    private void updateLanguageValue() {
        String language = currentLanguage();
        if (language.isEmpty()) {
            languageValue.setText(R.string.setting_language_system);
        } else if ("zh".equals(language)) {
            languageValue.setText(R.string.setting_language_chinese);
        } else {
            languageValue.setText(R.string.setting_language_english);
        }
    }

    private void showLanguageDialog() {
        String[] items = {
                getString(R.string.setting_language_system),
                getString(R.string.setting_language_english),
                getString(R.string.setting_language_chinese)
        };
        String language = currentLanguage();
        int checked = language.isEmpty() ? 0 : ("zh".equals(language) ? 2 : 1);

        new AlertDialog.Builder(this)
                .setTitle(R.string.setting_language)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    if (which == 0) {
                        AppCompatDelegate.setApplicationLocales(
                                LocaleListCompat.getEmptyLocaleList());
                    } else if (which == 1) {
                        AppCompatDelegate.setApplicationLocales(
                                LocaleListCompat.forLanguageTags("en"));
                    } else {
                        AppCompatDelegate.setApplicationLocales(
                                LocaleListCompat.forLanguageTags("zh-Hans"));
                    }
                    dialog.dismiss();
                })
                .show();
    }

    private void updateThemeValue() {
        String mode = prefs().getString(KEY_THEME, "system");
        if ("light".equals(mode)) {
            themeValue.setText(R.string.setting_theme_light);
        } else if ("dark".equals(mode)) {
            themeValue.setText(R.string.setting_theme_dark);
        } else {
            themeValue.setText(R.string.setting_theme_system);
        }
    }

    private void showThemeDialog() {
        String[] items = {
                getString(R.string.setting_theme_system),
                getString(R.string.setting_theme_light),
                getString(R.string.setting_theme_dark)
        };
        String mode = prefs().getString(KEY_THEME, "system");
        int checked = "light".equals(mode) ? 1 : ("dark".equals(mode) ? 2 : 0);

        new AlertDialog.Builder(this)
                .setTitle(R.string.setting_theme)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    String value = which == 1 ? "light" : (which == 2 ? "dark" : "system");
                    prefs().edit().putString(KEY_THEME, value).apply();
                    updateThemeValue();
                    dialog.dismiss();
                    AppToast.show(this, R.string.setting_theme_not_applied);
                })
                .show();
    }
}
