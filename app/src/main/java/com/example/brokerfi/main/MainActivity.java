package com.example.brokerfi.main;

import static com.example.brokerfi.core.config.ApiConfig.API_NOTIFICATION_NEWS2_USER;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.example.brokerfi.R;
import com.example.brokerfi.account.AccountListController;
import com.example.brokerfi.account.AddAccountActivity;
import com.example.brokerfi.account.ExportPrivateKeyActivity;
import com.example.brokerfi.account.GenerateAccountActivity;
import com.example.brokerfi.brokerfi.AtvActivity;
import com.example.brokerfi.brokerfi.BrokerActivity;
import com.example.brokerfi.brokerfi.model.Transaction;
import com.example.brokerfi.brokerfi.model.TransactionResponse;
import com.example.brokerfi.core.config.ChainConfig;
import com.example.brokerfi.core.model.ReturnAccountState;
import com.example.brokerfi.core.network.HTTPUtil;
import com.example.brokerfi.core.security.SecurityUtil;
import com.example.brokerfi.core.storage.StorageUtil;
import com.example.brokerfi.core.util.AvatarUtil;
import com.example.brokerfi.core.util.MyUtil;
import com.example.brokerfi.main.menu.NavigationHelper;
import com.example.brokerfi.news.NotificationActivity;
import com.example.brokerfi.notification.update.UpdateReminderCoordinator;
import com.example.brokerfi.receive.ReceiveActivity;
import com.example.brokerfi.send.SendActivity;
import com.example.brokerfi.swap.BrokerSwapActivity;
import com.example.brokerfi.token.AssetBalanceRow;
import com.example.brokerfi.token.TokenBalanceCache;
import com.example.brokerfi.token.TokenDetailActivity;
import com.example.brokerfi.token.TokenItem;
import com.example.brokerfi.token.TokenWalletHelper;
import com.example.brokerfi.token.wrappedbkc.wrappedBkcContractHelper;
import com.google.gson.Gson;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * BrokerChain Wallet 首页（Native Ledger）。
 *
 * 结构：账户行 → BKC 余额 → Send/Receive/Swap → BrokerFi → Tokens → Recent → 免责声明。
 * 账户切换、菜单弹层、通知、更新检查沿用原有逻辑。
 */
public class MainActivity extends AppCompatActivity {

    /** 保留给账户创建 / 切换流程使用的标记位。 */
    public static volatile boolean flag2 = true;

    private TextView balanceView;
    private TextView accountNameView;
    private TextView accountAddressView;
    private ImageView accountAvatarView;
    private ImageView accountArrow;
    private View accountPanel;
    private LinearLayout accountListContainer;
    private AccountListController accountListController;
    private TextView wbkcBalanceView;
    private TextView recentEmptyView;
    private View usdbRow;
    private View tx1Row;
    private View tx2Row;
    private NavigationHelper navigationHelper;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();

    private volatile boolean stopped = false;
    private String lastTxWallet;
    private long lastTxFetch;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            loadBalance();
            handler.postDelayed(this, 5000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_design);

        balanceView = findViewById(R.id.design_balance);
        accountNameView = findViewById(R.id.design_account_name);
        accountAddressView = findViewById(R.id.design_account_address);
        accountAvatarView = findViewById(R.id.design_account_avatar);
        accountArrow = findViewById(R.id.design_account_arrow);
        accountPanel = findViewById(R.id.design_account_panel);
        accountListContainer = findViewById(R.id.design_account_list);
        wbkcBalanceView = findViewById(R.id.design_wbkc_balance);
        recentEmptyView = findViewById(R.id.design_recent_empty);
        usdbRow = findViewById(R.id.design_usdb_row);
        tx1Row = findViewById(R.id.design_tx1_row);
        tx2Row = findViewById(R.id.design_tx2_row);

        // 示例代币与示例交易先隐藏，等真实数据回来再显示
        usdbRow.setVisibility(View.GONE);
        resetRecent();

        accountListController = new AccountListController(this, accountListContainer,
                (accountIndex, address) -> {
                    resetRecent();
                    bindAccount();
                    loadBalance();
                    loadRecentTransactions(true);
                    collapseAccountPanel();
                });

        bindAccount();
        bindClicks();
        setupMenu();
        checkForUpdateAfterLogin();
        startNotificationPolling();
    }

    @Override
    protected void onResume() {
        super.onResume();
        bindAccount();
        if (accountPanel.getVisibility() == View.VISIBLE && accountListController != null) {
            accountListController.refresh();
        }
        handler.removeCallbacks(tick);
        handler.post(tick);
        loadRecentTransactions(false);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopped = true;
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        networkExecutor.shutdownNow();
        if (accountListController != null) {
            accountListController.destroy();
        }
        super.onDestroy();
    }

    private void resetRecent() {
        tx1Row.setVisibility(View.GONE);
        tx2Row.setVisibility(View.GONE);
        recentEmptyView.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------- 账户与余额

    private void bindAccount() {
        String key = TokenWalletHelper.getCurrentPrivateKey(this);
        if (key == null) {
            accountNameView.setText(R.string.activity_main_add_account_first);
            accountAddressView.setText(R.string.activity_main_add_account_tip);
            accountAvatarView.setImageResource(R.drawable.ic_design_avatar);
            balanceView.setText("0");
            wbkcBalanceView.setText("—");
            return;
        }
        if (!SecurityUtil.isNewPrivateKeyFormat(key)) {
            accountNameView.setText(R.string.home_legacy_account);
            accountAddressView.setText(R.string.activity_main_old_account_required);
            accountAvatarView.setImageResource(R.drawable.ic_design_avatar);
            balanceView.setText("0");
            wbkcBalanceView.setText("—");
            return;
        }

        String address = SecurityUtil.GetAddress(key);
        int originalIndex = 0;
        String currentAccount = StorageUtil.getCurrentAccount(this);
        if (!TextUtils.isEmpty(currentAccount)) {
            try {
                originalIndex = Integer.parseInt(currentAccount);
            } catch (NumberFormatException ignored) {
            }
        }
        String nickname = StorageUtil.getAccountNickname(this, address);
        String displayName = TextUtils.isEmpty(nickname)
                ? getString(R.string.Account, originalIndex + 1)
                : nickname;
        accountNameView.setText(displayName);
        accountAddressView.setText(shortAddress(address));

        int avatarPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 32,
                getResources().getDisplayMetrics());
        accountAvatarView.setImageBitmap(AvatarUtil.loadAvatar(this, address, avatarPx));

        setAmount(balanceView, AssetBalanceRow.cachedBalance(
                this, address, TokenItem.nativeBkc()));

        final TokenItem wrapped = TokenItem.builtInwrappedBkc(
                wrappedBkcContractHelper.resolveContractAddress(this));
        String wrappedCached = AssetBalanceRow.cachedBalance(this, address, wrapped);
        if (TextUtils.isEmpty(wrappedCached)) {
            wbkcBalanceView.setText("—");
            TokenBalanceCache.prefetchTokenBalance(getApplicationContext(),
                    wrapped.getContractAddress(), true, () -> runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        String refreshed = AssetBalanceRow.cachedBalance(
                                MainActivity.this, address, wrapped);
                        if (!TextUtils.isEmpty(refreshed)) {
                            wbkcBalanceView.setText(refreshed);
                        }
                    }));
        } else {
            wbkcBalanceView.setText(wrappedCached);
        }
    }

    private void loadBalance() {
        try {
            executor.execute(() -> {
                String key = TokenWalletHelper.getCurrentPrivateKey(MainActivity.this);
                if (key == null || !SecurityUtil.isNewPrivateKeyFormat(key)) {
                    return;
                }
                try {
                    ReturnAccountState state = MyUtil.GetAddrAndBalance(key);
                    if (state == null) {
                        return;
                    }
                    final String balance = state.getBalance();
                    final String address = state.getAccountAddr();
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        String current = TokenWalletHelper.getWalletAddress(MainActivity.this);
                        if (!TextUtils.isEmpty(address) && !TextUtils.isEmpty(current)
                                && !TextUtils.equals(address, current)) {
                            bindAccount();
                            return;
                        }
                        setAmount(balanceView, balance);
                        cacheNativeBalance(address, balance);
                    });
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    private void cacheNativeBalance(String address, String balance) {
        if (TextUtils.isEmpty(address) || TextUtils.isEmpty(balance)) {
            return;
        }
        try {
            TokenItem nativeAsset = TokenItem.nativeBkc();
            BigInteger units = new BigDecimal(balance)
                    .movePointRight(nativeAsset.getDecimals())
                    .toBigIntegerExact();
            TokenBalanceCache.storeAssetBalance(this, address, nativeAsset, units);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- 最近交易

    private void loadRecentTransactions(boolean force) {
        String wallet = TokenWalletHelper.getWalletAddress(this);
        if (TextUtils.isEmpty(wallet)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && TextUtils.equals(wallet, lastTxWallet)
                && now - lastTxFetch < 15000L) {
            return;
        }
        lastTxWallet = wallet;
        lastTxFetch = now;

        final String address = wallet;
        try {
            networkExecutor.execute(() -> {
                List<Transaction> result = new ArrayList<>();
                try {
                    String fullUrl = ChainConfig.getGetTx2AccountUrl(address);
                    HttpURLConnection connection =
                            (HttpURLConnection) new URL(fullUrl).openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(10000);
                    connection.setRequestProperty("Accept", "application/json");
                    int code = connection.getResponseCode();
                    if (code == HttpURLConnection.HTTP_OK) {
                        InputStream input = connection.getInputStream();
                        BufferedReader reader =
                                new BufferedReader(new InputStreamReader(input));
                        StringBuilder builder = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) {
                            builder.append(line);
                        }
                        reader.close();
                        input.close();

                        TransactionResponse response = new Gson().fromJson(
                                builder.toString(), TransactionResponse.class);
                        if (response != null && response.getData() != null) {
                            String mine = address.toLowerCase(Locale.US);
                            for (Transaction tx : response.getData()) {
                                if (tx == null) {
                                    continue;
                                }
                                String from = tx.getFrom() == null
                                        ? "" : tx.getFrom().toLowerCase(Locale.US);
                                String to = tx.getTo() == null
                                        ? "" : tx.getTo().toLowerCase(Locale.US);
                                if (from.equals(mine) || to.equals(mine)
                                        || from.equals("faucet")) {
                                    result.add(tx);
                                    if (result.size() == 2) {
                                        break;
                                    }
                                }
                            }
                        }
                    }
                    connection.disconnect();
                } catch (Exception ignored) {
                }

                final List<Transaction> finalResult = result;
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        renderRecent(finalResult, address);
                    }
                });
            });
        } catch (Exception ignored) {
        }
    }

    private void renderRecent(List<Transaction> transactions, String wallet) {
        if (transactions == null || transactions.isEmpty()) {
            tx1Row.setVisibility(View.GONE);
            tx2Row.setVisibility(View.GONE);
            recentEmptyView.setVisibility(View.VISIBLE);
            return;
        }
        recentEmptyView.setVisibility(View.GONE);
        bindTxRow(true, transactions.get(0), wallet);
        if (transactions.size() > 1) {
            bindTxRow(false, transactions.get(1), wallet);
        } else {
            tx2Row.setVisibility(View.GONE);
        }
    }

    private void bindTxRow(boolean first, Transaction tx, String wallet) {
        View row = findViewById(first ? R.id.design_tx1_row : R.id.design_tx2_row);
        ImageView icon = findViewById(first ? R.id.design_tx1_icon : R.id.design_tx2_icon);
        TextView title = findViewById(first ? R.id.design_tx1_title : R.id.design_tx2_title);
        TextView subtitle = findViewById(first ? R.id.design_tx1_sub : R.id.design_tx2_sub);
        TextView amount = findViewById(first ? R.id.design_tx1_amount : R.id.design_tx2_amount);

        String mine = wallet.toLowerCase(Locale.US);
        String from = tx.getFrom() == null ? "" : tx.getFrom().toLowerCase(Locale.US);
        String to = tx.getTo() == null ? "" : tx.getTo().toLowerCase(Locale.US);

        boolean sent = from.equals(mine);
        boolean received = !sent && (to.equals(mine) || from.equals("faucet"));
        if (!sent && !received) {
            row.setVisibility(View.GONE);
            return;
        }

        String counterparty = sent ? tx.getTo() : tx.getFrom();
        if (counterparty == null) {
            counterparty = "";
        }
        if (counterparty.equalsIgnoreCase("faucet")) {
            counterparty = getString(R.string.eco_faucet);
        } else if (!counterparty.isEmpty()) {
            counterparty = shortAddress(counterparty);
        }

        String when = relativeTime(tx.getTimestamp());
        String subtitleText = counterparty.isEmpty()
                ? when
                : (when.isEmpty() ? counterparty : counterparty + " · " + when);

        title.setText(received ? R.string.home_received : R.string.home_sent);
        subtitle.setText(subtitleText);
        amount.setText((received ? "+ " : "− ") + formatBkc(tx.getValue()));
        icon.setImageResource(received
                ? R.drawable.ic_design_receive
                : R.drawable.ic_design_send);
        icon.setColorFilter(getResources().getColor(R.color.broker_ink));
        row.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------- 菜单与通知

    private void setupMenu() {
        ImageView menuView = findViewById(R.id.design_menu);
        ImageView noticeView = findViewById(R.id.design_notification);
        View actionBar = findViewById(R.id.action_bar);
        navigationHelper = new NavigationHelper(menuView, actionBar, this, noticeView, false);
    }

    private void checkForUpdateAfterLogin() {
        Intent launchIntent = getIntent();
        if (!launchIntent.getBooleanExtra(
                UpdateReminderCoordinator.EXTRA_CHECK_UPDATE_AFTER_LOGIN, false)) {
            return;
        }
        launchIntent.removeExtra(UpdateReminderCoordinator.EXTRA_CHECK_UPDATE_AFTER_LOGIN);
        getWindow().getDecorView().post(() ->
                UpdateReminderCoordinator.checkAndShow(this));
    }

    private void startNotificationPolling() {
        new Thread(() -> {
            while (!stopped) {
                boolean alertsEnabled = getSharedPreferences("app_settings", MODE_PRIVATE)
                        .getBoolean("notify_new_messages", true);
                if (!alertsEnabled) {
                    try {
                        Thread.sleep(10000L);
                    } catch (InterruptedException e) {
                        return;
                    }
                    continue;
                }
                try {
                    byte[] bytes = HTTPUtil.doGet2(API_NOTIFICATION_NEWS2_USER, null);
                    String noticeString = new String(bytes);
                    JSONObject json = new JSONObject(noticeString);
                    JSONArray array = (JSONArray) json.get("data");
                    Integer maxId = 0;
                    String title = "";
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject item = (JSONObject) array.get(i);
                        Integer id = (Integer) item.get("id");
                        if (id > maxId) {
                            title = item.getString("title");
                            maxId = id;
                        }
                    }
                    String currentIdString = StorageUtil.getNoticeId(this);
                    Integer currentId = 0;
                    if (currentIdString != null) {
                        currentId = Integer.parseInt(currentIdString);
                    }
                    if (currentId < maxId) {
                        final Integer finalMaxId = maxId;
                        final String finalTitle = title;
                        runOnUiThread(() -> new AlertDialog.Builder(this)
                                .setTitle("")
                                .setMessage(getString(R.string.main_message_you_have_a_new_message)
                                        + " " + finalTitle + " "
                                        + getString(R.string.main_message_please_check_it_out))
                                .setPositiveButton(R.string.main_button_ok, (dialog, which) -> {
                                    StorageUtil.saveNoticeId(
                                            MainActivity.this, String.valueOf(finalMaxId));
                                    startActivity(new Intent(
                                            MainActivity.this, NotificationActivity.class));
                                })
                                .show());
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
                try {
                    Thread.sleep(10000L);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }).start();
    }

    // ---------------------------------------------------------------- 格式化

    private String formatBkc(String weiRaw) {
        if (TextUtils.isEmpty(weiRaw)) {
            return "0";
        }
        try {
            BigDecimal bkc = new BigDecimal(weiRaw.trim())
                    .movePointLeft(18)
                    .stripTrailingZeros();
            if (bkc.scale() < 0) {
                bkc = bkc.setScale(0);
            }
            return new DecimalFormat("#,##0.######").format(bkc);
        } catch (Exception e) {
            return "0";
        }
    }

    private String relativeTime(String timestamp) {
        if (TextUtils.isEmpty(timestamp)) {
            return "";
        }
        Date date = parseDate(timestamp);
        if (date == null) {
            return "";
        }
        long diff = System.currentTimeMillis() - date.getTime();
        if (diff < 60000L) {
            return getString(R.string.home_just_now);
        }
        if (diff < 3600000L) {
            return getString(R.string.home_minutes_ago, diff / 60000L);
        }
        if (diff < 86400000L) {
            return getString(R.string.home_hours_ago, diff / 3600000L);
        }
        if (diff < 604800000L) {
            return getString(R.string.home_days_ago, diff / 86400000L);
        }
        return new SimpleDateFormat("MM/dd", Locale.US).format(date);
    }

    private Date parseDate(String timestamp) {
        String[] patterns = {
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        };
        for (String pattern : patterns) {
            try {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
                format.setTimeZone(TimeZone.getTimeZone("UTC"));
                return format.parse(timestamp);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private void setAmount(TextView view, String raw) {
        if (TextUtils.isEmpty(raw)) {
            // 首次加载、还没有缓存时显示占位，避免把"未加载"误读成 0 余额
            view.setText("—");
            return;
        }
        try {
            BigDecimal value = new BigDecimal(raw.trim());
            view.setText(new DecimalFormat("#,##0.######").format(value));
        } catch (Exception e) {
            view.setText(raw);
        }
    }

    private String shortAddress(String address) {
        String full = address.startsWith("0x") ? address : "0x" + address;
        return full.length() > 14
                ? full.substring(0, 6) + "…" + full.substring(full.length() - 4)
                : full;
    }

    // ---------------------------------------------------------------- 交互

    private void toggleAccountPanel() {
        if (accountPanel.getVisibility() == View.VISIBLE) {
            collapseAccountPanel();
            return;
        }

        accountPanel.setVisibility(View.VISIBLE);
        accountPanel.setAlpha(0f);
        float offset = 12f * getResources().getDisplayMetrics().density;
        accountPanel.setTranslationY(-offset);
        accountPanel.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .start();
        accountArrow.animate()
                .rotation(90f)
                .setDuration(180L)
                .start();

        accountListController.refresh();
    }

    private void collapseAccountPanel() {
        if (accountPanel.getVisibility() != View.VISIBLE) {
            return;
        }
        bindAccount();
        accountArrow.animate()
                .rotation(0f)
                .setDuration(180L)
                .start();

        float offset = 12f * getResources().getDisplayMetrics().density;
        accountPanel.animate()
                .alpha(0f)
                .translationY(-offset)
                .setDuration(160L)
                .withEndAction(() -> {
                    accountPanel.setVisibility(View.GONE);
                    accountPanel.setAlpha(1f);
                    accountPanel.setTranslationY(0f);
                })
                .start();
    }

    private void bindClicks() {
        findViewById(R.id.design_topbar_logo).setOnClickListener(view -> {
            if (accountPanel.getVisibility() == View.VISIBLE) {
                collapseAccountPanel();
            } else {
                NestedScrollView scroll = findViewById(R.id.design_home_scroll);
                if (scroll != null) {
                    scroll.smoothScrollTo(0, 0);
                }
            }
        });

        findViewById(R.id.design_account_arrow_touch).setOnClickListener(view ->
                toggleAccountPanel());

        findViewById(R.id.design_import_account).setOnClickListener(view ->
                startActivity(new Intent(this, AddAccountActivity.class)));

        findViewById(R.id.design_generate_account).setOnClickListener(view ->
                startActivity(new Intent(this, GenerateAccountActivity.class)));

        findViewById(R.id.design_export_key).setOnClickListener(view ->
                startActivity(new Intent(this, ExportPrivateKeyActivity.class)));

        findViewById(R.id.design_action_send).setOnClickListener(view -> {
            if (!SecurityUtil.isNewPrivateKeyFormat(
                    StorageUtil.getCurrentPrivatekey(MainActivity.this))) {
                Toast.makeText(this, R.string.main_toast_send_old_account,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new Intent(this, SendActivity.class));
        });

        findViewById(R.id.design_action_receive).setOnClickListener(view -> {
            if (!SecurityUtil.isNewPrivateKeyFormat(
                    StorageUtil.getCurrentPrivatekey(MainActivity.this))) {
                Toast.makeText(this, R.string.main_toast_receive_old_account,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new Intent(this, ReceiveActivity.class));
        });

        findViewById(R.id.design_action_swap).setOnClickListener(view -> {
            if (!SecurityUtil.isNewPrivateKeyFormat(
                    StorageUtil.getCurrentPrivatekey(MainActivity.this))) {
                Toast.makeText(this, R.string.main_toast_swap_old_account,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new Intent(this, BrokerSwapActivity.class));
        });

        findViewById(R.id.design_brokerfi_entry).setOnClickListener(view -> {
            if (!SecurityUtil.isNewPrivateKeyFormat(
                    StorageUtil.getCurrentPrivatekey(MainActivity.this))) {
                Toast.makeText(this, R.string.main_toast_broker_old_account,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new Intent(this, BrokerActivity.class));
        });

        findViewById(R.id.design_manage_tokens).setOnClickListener(view ->
                startActivity(new Intent(this, TokenDetailActivity.class)));

        findViewById(R.id.design_view_all).setOnClickListener(view ->
                startActivity(new Intent(this, AtvActivity.class)));

        findViewById(R.id.design_tab_ecosystem).setOnClickListener(view ->
                startActivity(new Intent(this, EcosystemActivity.class)));

        findViewById(R.id.design_tab_wallet).setOnClickListener(view -> {
            // 已经在钱包页
        });

        findViewById(R.id.design_disclaimer_link).setOnClickListener(view ->
                new AlertDialog.Builder(this)
                        .setTitle(R.string.main_title)
                        .setMessage(R.string.main_disclaimer_full)
                        .setPositiveButton(R.string.main_button_confirm, null)
                        .show());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        IntentResult intentResult = IntentIntegrator.parseActivityResult(
                requestCode, resultCode, data);
        if (intentResult != null && intentResult.getContents() != null) {
            Intent intent = new Intent(this, SendActivity.class);
            intent.putExtra("scannedData", intentResult.getContents());
            startActivity(intent);
        }
    }

    @Override
    public void onBackPressed() {
        if (navigationHelper != null && navigationHelper.isPopupVisible()) {
            navigationHelper.hidePopup();
        } else if (accountPanel != null && accountPanel.getVisibility() == View.VISIBLE) {
            collapseAccountPanel();
        } else {
            new AlertDialog.Builder(this)
                    .setMessage(R.string.Exit_Confirm)
                    .setCancelable(false)
                    .setPositiveButton(R.string.Yes, (dialog, id) -> finishAffinity())
                    .setNegativeButton(R.string.No, null)
                    .show();
        }
    }
}
