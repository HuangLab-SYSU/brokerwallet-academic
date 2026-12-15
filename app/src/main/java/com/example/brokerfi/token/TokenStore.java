package com.example.brokerfi.token;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.example.brokerfi.token.wrappedbkc.wrappedBkcConfig;
import com.example.brokerfi.token.wrappedbkc.wrappedBkcContractHelper;
import com.example.brokerfi.core.blockchain.ChainAddressUtil;
import com.example.brokerfi.core.config.ChainConfig;
import com.example.brokerfi.swap.BrokerSwapConfig;
import com.example.brokerfi.swap.SwapAsset;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Persists imported tokens and per-token enabled state. */
public final class TokenStore {
    public static List<TokenItem> getWalletAssets(Context context) {
        cleanupLegacyProtocolAssets(context);
        importConfiguredAssets(context);
        return getEnabledAssets(context, wrappedBkcContractHelper.resolveContractAddress(context));
    }

    /**
     * 旧版本会把 BrokerSwap 的 wBKC 合约作为独立资产导入，导致钱包里出现两个 wBKC。
     * 这里把多余的协议代币清掉，只保留官方 wBKC 和 mUSDT。
     */
    private static void cleanupLegacyProtocolAssets(Context context) {
        try {
            BrokerSwapConfig config = BrokerSwapConfig.load(context);
            removeCustom(context, config.wbkc());
        } catch (Exception ignored) {
            // 没有 swap 部署文件时无需清理
        }
    }

    private static void removeCustom(Context context, String contractAddress) {
        String addr = ChainAddressUtil.normalizeAddress(contractAddress);
        if (TextUtils.isEmpty(addr)) {
            return;
        }
        String official = ChainAddressUtil.normalizeAddress(
                wrappedBkcContractHelper.resolveContractAddress(context));
        if (addr.equals(official)) {
            return;
        }
        SharedPreferences prefs = prefs(context);
        Map<String, TokenItem> custom = loadCustomMap(prefs);
        if (custom.remove(addr) != null) {
            saveCustomMap(prefs, custom);
        }
        prefs.edit().remove(KEY_ENABLED_PREFIX + addr).apply();
    }

    private static void importConfiguredAssets(Context context) {
        if (ChainConfig.useLocalBrokerChainNode()) return;
        try {
            importProtocolAssets(context, BrokerSwapConfig.load(context));
        } catch (Exception ignored) {
            // The asset list can still display native and manually imported assets.
        }
    }

    public static synchronized void importProtocolAssets(
            Context context, BrokerSwapConfig config) {
        // BrokerSwap 的 wBKC 只作为池子内部资产，不再作为钱包代币展示，避免出现两个 wBKC。
        addProtocolAsset(context, config.musdt(), SwapAsset.MUSDT, "Mock USDT (test)");
    }

    private static void addProtocolAsset(
            Context context, String contract, SwapAsset asset, String name) {
        if (contains(context, contract)) {
            updateProtocolAssetName(context, contract, name);
            return;
        }
        TokenItem item = new TokenItem();
        item.setContractAddress(contract);
        item.setSymbol(asset.symbol);
        item.setName(name);
        item.setDecimals(asset.decimals);
        addCustom(context, item);
    }

    private static void updateProtocolAssetName(
            Context context, String contract, String name) {
        String addr = ChainAddressUtil.normalizeAddress(contract);
        if (TextUtils.isEmpty(addr)) {
            return;
        }
        SharedPreferences prefs = prefs(context);
        Map<String, TokenItem> custom = loadCustomMap(prefs);
        TokenItem existing = custom.get(addr);
        if (existing != null && !TextUtils.equals(name, existing.getName())) {
            existing.setName(name);
            saveCustomMap(prefs, custom);
        }
    }


    private static final String PREFS = "token_store";
    private static final String LEGACY_PREFS = "wbkc_token_store";
    private static final String KEY_CUSTOM = "custom_tokens";
    private static final String KEY_ENABLED_PREFIX = "enabled_";
    private static final Gson GSON = new Gson();

    private TokenStore() {
    }

    private static void migrateLegacyPrefs(Context context) {
        SharedPreferences legacy = context.getApplicationContext()
                .getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE);
        SharedPreferences current = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!legacy.getAll().isEmpty() && current.getAll().isEmpty()) {
            SharedPreferences.Editor editor = current.edit();
            for (java.util.Map.Entry<String, ?> entry : legacy.getAll().entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (value instanceof String) {
                    editor.putString(key, (String) value);
                } else if (value instanceof Boolean) {
                    editor.putBoolean(key, (Boolean) value);
                } else if (value instanceof Integer) {
                    editor.putInt(key, (Integer) value);
                } else if (value instanceof Long) {
                    editor.putLong(key, (Long) value);
                } else if (value instanceof Float) {
                    editor.putFloat(key, (Float) value);
                }
            }
            editor.apply();
        }
    }

    public static List<TokenItem> loadAll(Context context, String wrappedBkcContractAddress) {
        List<TokenItem> result = new ArrayList<>();
        TokenItem wbkc = TokenItem.builtInwrappedBkc(wrappedBkcContractAddress);
        wbkc.setEnabled(isEnabled(context, wbkc.getContractAddress(), true));
        result.add(wbkc);

        SharedPreferences prefs = prefs(context);
        Map<String, TokenItem> custom = loadCustomMap(prefs);
        for (TokenItem item : custom.values()) {
            String addr = ChainAddressUtil.normalizeAddress(item.getContractAddress());
            if (TextUtils.isEmpty(addr) || addr.equals(wbkc.getContractAddress())) {
                continue;
            }
            item.setContractAddress(addr);
            item.setBuiltIn(false);
            item.setEnabled(isEnabled(context, addr, true));
            if (TextUtils.isEmpty(item.getCategory())) {
                item.setCategory("");
            }
            result.add(item);
        }
        return result;
    }

    public static void setEnabled(Context context, String contractAddress, boolean enabled) {
        if (context == null || TextUtils.isEmpty(contractAddress)) {
            return;
        }
        String key = KEY_ENABLED_PREFIX + ChainAddressUtil.normalizeAddress(contractAddress);
        prefs(context).edit().putBoolean(key, enabled).apply();
    }

    public static boolean isEnabled(Context context, String contractAddress, boolean defaultValue) {
        if (context == null || TextUtils.isEmpty(contractAddress)) {
            return defaultValue;
        }
        String key = KEY_ENABLED_PREFIX + ChainAddressUtil.normalizeAddress(contractAddress);
        return prefs(context).getBoolean(key, defaultValue);
    }

    public static boolean contains(Context context, String contractAddress) {
        String addr = ChainAddressUtil.normalizeAddress(contractAddress);
        if (TextUtils.isEmpty(addr)) {
            return false;
        }
        String wbkc = ChainAddressUtil.normalizeAddress(wrappedBkcContractHelper.resolveContractAddress(context));
        if (addr.equals(wbkc)) {
            return true;
        }
        return loadCustomMap(prefs(context)).containsKey(addr);
    }

    public static List<TokenItem> getEnabledTokens(Context context, String wrappedBkcContractAddress) {
        List<TokenItem> result = new ArrayList<>();
        for (TokenItem item : loadAll(context, wrappedBkcContractAddress)) {
            if (item.isEnabled()) {
                result.add(item);
            }
        }
        return result;
    }
    /** Assets includes native BKC without persisting a fake ERC-20 contract. */
    public static List<TokenItem> getEnabledAssets(Context context, String wrappedBkcContractAddress) {
        List<TokenItem> assets=new ArrayList<>(); assets.add(TokenItem.nativeBkc());
        assets.addAll(getEnabledTokens(context,wrappedBkcContractAddress)); return assets;
    }

    public static String resolveSymbol(Context context, String contractAddress, String wrappedBkcContractAddress) {
        String target = ChainAddressUtil.normalizeAddress(contractAddress);
        if (TokenItem.NATIVE_BKC.equals(target)) return "BKC";
        if (TextUtils.isEmpty(target)) {
            return wrappedBkcConfig.SYMBOL;
        }
        for (TokenItem item : loadAll(context, wrappedBkcContractAddress)) {
            if (target.equals(ChainAddressUtil.normalizeAddress(item.getContractAddress()))) {
                return !TextUtils.isEmpty(item.getSymbol()) ? item.getSymbol() : wrappedBkcConfig.SYMBOL;
            }
        }
        return wrappedBkcConfig.SYMBOL;
    }

    public static void addCustom(Context context, TokenItem item) {
        if (context == null || item == null || TextUtils.isEmpty(item.getContractAddress())) {
            return;
        }
        SharedPreferences prefs = prefs(context);
        Map<String, TokenItem> custom = loadCustomMap(prefs);
        String addr = ChainAddressUtil.normalizeAddress(item.getContractAddress());
        item.setContractAddress(addr);
        item.setBuiltIn(false);
        if (TextUtils.isEmpty(item.getCategory())) {
            item.setCategory("");
        }
        custom.put(addr, item);
        saveCustomMap(prefs, custom);
        setEnabled(context, addr, true);
    }

    private static SharedPreferences prefs(Context context) {
        migrateLegacyPrefs(context);
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Map<String, TokenItem> loadCustomMap(SharedPreferences prefs) {
        String json = prefs.getString(KEY_CUSTOM, "[]");
        Type type = new TypeToken<List<TokenItem>>() {}.getType();
        List<TokenItem> list = GSON.fromJson(json, type);
        Map<String, TokenItem> map = new LinkedHashMap<>();
        if (list == null) {
            return map;
        }
        for (TokenItem item : list) {
            if (item == null || TextUtils.isEmpty(item.getContractAddress())) {
                continue;
            }
            map.put(ChainAddressUtil.normalizeAddress(item.getContractAddress()), item);
        }
        return map;
    }

    private static void saveCustomMap(SharedPreferences prefs, Map<String, TokenItem> map) {
        List<TokenItem> list = new ArrayList<>(map.values());
        prefs.edit().putString(KEY_CUSTOM, GSON.toJson(list)).apply();
    }
}
