package com.example.brokerfi.account;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.brokerfi.common.ui.AppToast;
import com.example.brokerfi.R;
import com.example.brokerfi.core.model.ReturnAccountState;
import com.example.brokerfi.core.security.SecurityUtil;
import com.example.brokerfi.core.storage.StorageUtil;
import com.example.brokerfi.core.util.AvatarUtil;
import com.example.brokerfi.core.util.FormatUtil;
import com.example.brokerfi.core.util.MyUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 账户列表渲染与账户切换，账号页面（SelectAccountActivity）和首页展开面板共用，
 * 保证两处的名称、头像、余额与选中状态一致。
 */
public class AccountListController {

    public interface OnAccountSelected {
        void onAccountSelected(int accountIndex, String address);
    }

    private static final String PREF_HIDDEN_ACCOUNTS = "hidden_accounts";
    private static final String PREFS_NAME = "MyPrefs";

    private final AppCompatActivity activity;
    private final LinearLayout container;
    private final OnAccountSelected listener;
    private final ExecutorService service = Executors.newCachedThreadPool();
    private final Lock renderLock = new ReentrantLock();

    private RelativeLayout currentLayout;
    private boolean hiddenAccountsExpanded;
    private volatile boolean destroyed;
    private final ActivityResultLauncher<String> avatarPicker;
    private String pendingAvatarAddress;

    public AccountListController(AppCompatActivity activity, LinearLayout container,
                                 OnAccountSelected listener) {
        this.activity = activity;
        this.container = container;
        this.listener = listener;
        avatarPicker = activity.registerForActivityResult(
                new ActivityResultContracts.GetContent(), this::onAvatarPicked);
    }

    public boolean isHiddenExpanded() {
        return hiddenAccountsExpanded;
    }

    public void collapseHidden() {
        hiddenAccountsExpanded = false;
        refresh();
    }

    public void destroy() {
        destroyed = true;
        service.shutdownNow();
    }

    public void refresh() {
        if (destroyed) {
            return;
        }
        // 从 UI 线程调用时不能在这里等待网络，放到后台线程执行
        service.execute(this::refreshInternal);
    }

    private void refreshInternal() {
        showLoadingIfEmpty();

        String account = StorageUtil.getPrivateKey(activity);
        List<ReturnAccountState> list = new ArrayList<>();
        if (account != null) {
            String[] split = account.split(";");

            ConcurrentHashMap<Integer, ReturnAccountState> map = new ConcurrentHashMap<>();
            CountDownLatch latch = new CountDownLatch(1);
            List<String> list1 = new ArrayList<>(Arrays.asList(split));
            String[] pks = list1.toArray(new String[0]);
            String[] addrs = new String[pks.length];
            for (int i = 0; i < pks.length; i++) {
                addrs[i] = SecurityUtil.GetAddress(pks[i]);
            }
            service.execute(() -> {
                ReturnAccountState[] state = MyUtil.GetAddrAndBalance2(addrs);
                if (state != null) {
                    for (int i = 0; i < state.length; i++) {
                        map.put(i, state[i]);
                    }
                }
                latch.countDown();
            });

            try {
                latch.await();
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            for (int i = 0; i < split.length; i++) {
                if (map.containsKey(i)) {
                    ReturnAccountState accountState = map.get(i);
                    String accountName = activity.getString(R.string.Account, i + 1);
                    accountState.setAccountName(accountName);
                    accountState.setAccountIndex(i);
                    accountState.setNewPrivateKeyFormat(
                            SecurityUtil.isNewPrivateKeyFormat(split[i]));
                    list.add(accountState);
                }
            }
        }

        renderLock.lock();
        try {
            String hiddenAccountsStr = getHiddenAccounts();
            Set<String> hiddenAccounts = new HashSet<>();
            if (!TextUtils.isEmpty(hiddenAccountsStr)) {
                hiddenAccounts.addAll(Arrays.asList(hiddenAccountsStr.split(";")));
            }

            List<ReturnAccountState> visibleAccounts = new ArrayList<>();
            List<ReturnAccountState> hiddenAccountList = new ArrayList<>();
            for (ReturnAccountState accountState : list) {
                if (hiddenAccounts.contains(accountState.getAccountAddr())) {
                    accountState.setHidden(true);
                    hiddenAccountList.add(accountState);
                } else {
                    accountState.setHidden(false);
                    visibleAccounts.add(accountState);
                }
            }

            final List<ReturnAccountState> visible = visibleAccounts;
            final List<ReturnAccountState> hidden = hiddenAccountList;
            activity.runOnUiThread(() -> {
                if (destroyed || activity.isFinishing()) {
                    return;
                }
                container.removeAllViews();

                if (visible.isEmpty()) {
                    TextView emptyText = new TextView(activity);
                    emptyText.setText(R.string.Empty_Account_Warning);
                    emptyText.setTextColor(activity.getResources().getColor(R.color.grey_60));
                    emptyText.setTextSize(16);
                    emptyText.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    params.setMargins(0, dp(100), 0, 0);
                    emptyText.setLayoutParams(params);
                    container.addView(emptyText);
                } else {
                    for (ReturnAccountState accountState : visible) {
                        renderAccountItem(accountState, false);
                    }
                }

                if (!hidden.isEmpty()) {
                    renderHiddenAccountsSection(hidden);
                }
            });
        } finally {
            renderLock.unlock();
        }
    }

    private void showLoadingIfEmpty() {
        activity.runOnUiThread(() -> {
            if (destroyed || activity.isFinishing()) {
                return;
            }
            if (container.getChildCount() == 0) {
                TextView loading = new TextView(activity);
                loading.setText(activity.getString(R.string.home_loading_accounts));
                loading.setTextColor(activity.getResources().getColor(R.color.grey_60));
                loading.setTextSize(14);
                loading.setGravity(Gravity.CENTER);
                loading.setPadding(0, dp(60), 0, 0);
                container.addView(loading);
            }
        });
    }

    private void renderAccountItem(ReturnAccountState accountState, boolean isHiddenItem) {
        RelativeLayout row = new RelativeLayout(activity);
        row.setLayoutParams(new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT));
        row.setPadding(dp(16), dp(16), dp(16), dp(16));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        if (isHiddenItem) {
            row.setAlpha(0.7f);
        }
        row.setTag(accountState.getAccountIndex());
        row.setOnClickListener(v -> handleRowClick(row, accountState));

        row.setOnLongClickListener(v -> {
            String accountAddress = accountState.getAccountAddr();
            if (!TextUtils.isEmpty(accountAddress)) {
                ClipboardManager clipboard =
                        (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clip = ClipData.newPlainText("Account Address", accountAddress);
                clipboard.setPrimaryClip(clip);
                AppToast.show(activity, R.string.copy_success);
            }
            return true;
        });

        ImageView avatar = new ImageView(activity);
        int avatarSizePx = dp(39);
        RelativeLayout.LayoutParams avatarParams =
                new RelativeLayout.LayoutParams(avatarSizePx, avatarSizePx);
        avatarParams.addRule(RelativeLayout.CENTER_VERTICAL);
        avatar.setId(R.id.sendicon);
        avatar.setLayoutParams(avatarParams);
        avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
        avatar.setImageBitmap(
                AvatarUtil.loadAvatar(activity, accountState.getAccountAddr(), avatarSizePx));
        row.addView(avatar);

        LinearLayout leftInfo = new LinearLayout(activity);
        leftInfo.setId(View.generateViewId());
        RelativeLayout.LayoutParams leftParams = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT);
        leftParams.leftMargin = dp(16);
        leftParams.addRule(RelativeLayout.RIGHT_OF, R.id.sendicon);
        leftInfo.setLayoutParams(leftParams);
        leftInfo.setOrientation(LinearLayout.VERTICAL);

        boolean isNewFormat = accountState.isNewPrivateKeyFormat();

        LinearLayout nameLayout = new LinearLayout(activity);
        nameLayout.setOrientation(LinearLayout.HORIZONTAL);
        nameLayout.setGravity(Gravity.CENTER_VERTICAL);

        TextView nameView = new TextView(activity);
        String addr = accountState.getAccountAddr();
        String nickname = (addr == null) ? null : StorageUtil.getAccountNickname(activity, addr);
        nameView.setText(nickname != null ? nickname : accountState.getAccountName());
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        nameView.setTextColor(activity.getResources().getColor(R.color.black));
        nameView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!isNewFormat) {
            nameView.setPaintFlags(nameView.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            nameView.setTextColor(activity.getResources().getColor(R.color.red_127));
        }
        nameLayout.addView(nameView);
        leftInfo.addView(nameLayout);

        TextView addressView = new TextView(activity);
        String address = accountState.getAccountAddr();
        if (isNewFormat && address != null && !address.startsWith("0x")) {
            addressView.setText(activity.getString(R.string.Address_0x, address));
        } else {
            addressView.setText(address);
        }
        addressView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        addressView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        leftInfo.addView(addressView);

        if (!isNewFormat) {
            TextView warning = new TextView(activity);
            warning.setText(R.string.Old_Account_Warning);
            warning.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8);
            warning.setTextColor(activity.getResources().getColor(R.color.red_127));
            warning.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            leftInfo.addView(warning);
        }
        row.addView(leftInfo);

        ImageView more = new ImageView(activity);
        RelativeLayout.LayoutParams moreParams = new RelativeLayout.LayoutParams(48, 48);
        moreParams.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        moreParams.addRule(RelativeLayout.CENTER_VERTICAL);
        moreParams.rightMargin = 8;
        more.setLayoutParams(moreParams);
        more.setImageResource(R.drawable.ic_more_vert);
        more.setColorFilter(Color.BLACK);
        more.setScaleType(ImageView.ScaleType.CENTER);
        more.setClickable(true);
        more.setId(View.generateViewId());
        more.setOnClickListener(v -> showAccountMenu(more, accountState));
        row.addView(more);

        TextView balanceView = new TextView(activity);
        balanceView.setId(View.generateViewId());
        String formattedBalance = FormatUtil.formatBalance(accountState.getBalance());
        balanceView.setText(activity.getString(R.string.BKC, formattedBalance));
        balanceView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        balanceView.setTextColor(activity.getResources().getColor(R.color.black));
        RelativeLayout.LayoutParams balanceParams = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT);
        balanceParams.addRule(RelativeLayout.LEFT_OF, more.getId());
        balanceParams.addRule(RelativeLayout.CENTER_VERTICAL);
        balanceParams.rightMargin = 16;
        balanceView.setLayoutParams(balanceParams);
        row.addView(balanceView);

        container.addView(row);
    }

    private void handleRowClick(RelativeLayout row, ReturnAccountState accountState) {
        if (currentLayout != null && currentLayout != row) {
            currentLayout.setBackgroundColor(Color.WHITE);
        }
        row.setBackgroundColor(Color.rgb(229, 231, 235));
        currentLayout = row;

        StorageUtil.saveCurrentAccount(activity,
                String.valueOf(accountState.getAccountIndex()));

        if (listener != null) {
            listener.onAccountSelected(
                    accountState.getAccountIndex(), accountState.getAccountAddr());
        }
    }

    private void showAccountMenu(View anchor, ReturnAccountState accountState) {
        View content = LayoutInflater.from(activity)
                .inflate(R.layout.popup_account_menu, null);
        PopupWindow popup = new PopupWindow(content, dp(190),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));

        TextView hideLabel = content.findViewById(R.id.menu_hide_label);
        hideLabel.setText(accountState.isHidden()
                ? R.string.account_menu_show
                : R.string.account_menu_hide);

        content.findViewById(R.id.menu_details).setOnClickListener(v -> {
            popup.dismiss();
            openDetails(accountState);
        });
        content.findViewById(R.id.menu_copy).setOnClickListener(v -> {
            popup.dismiss();
            copyAddress(accountState);
        });
        content.findViewById(R.id.menu_rename).setOnClickListener(v -> {
            popup.dismiss();
            showRenameDialog(accountState);
        });
        content.findViewById(R.id.menu_avatar).setOnClickListener(v -> {
            popup.dismiss();
            pendingAvatarAddress = accountState.getAccountAddr();
            avatarPicker.launch("image/*");
        });
        content.findViewById(R.id.menu_hide).setOnClickListener(v -> {
            popup.dismiss();
            toggleAccountVisibility(accountState);
        });

        popup.showAsDropDown(anchor, 0, dp(4), Gravity.END);
    }

    private void openDetails(ReturnAccountState accountState) {
        Intent intent = new Intent(activity, AccountDetailActivity.class);
        intent.putExtra("accountIndex",
                String.valueOf(accountState.getAccountIndex()));
        intent.putExtra("accountAddress", accountState.getAccountAddr());
        intent.putExtra("accountName", accountState.getAccountName());
        activity.startActivity(intent);
    }

    private void copyAddress(ReturnAccountState accountState) {
        String address = accountState.getAccountAddr();
        if (TextUtils.isEmpty(address)) {
            return;
        }
        ClipboardManager clipboard =
                (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Account Address", address));
        AppToast.show(activity, R.string.copy_success);
    }

    private void showRenameDialog(ReturnAccountState accountState) {
        final EditText input = new EditText(activity);
        input.setHint(R.string.activity_account_detail_rename_hint);
        String current = StorageUtil.getAccountNickname(
                activity, accountState.getAccountAddr());
        input.setText(current != null ? current : accountState.getAccountName());
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(activity)
                .setTitle(R.string.activity_account_detail_rename_title)
                .setView(input)
                .setPositiveButton(R.string.activity_account_detail_rename_save,
                        (dialog, which) -> {
                            String nickname = input.getText().toString().trim();
                            if (nickname.isEmpty()) {
                                AppToast.show(activity,
                                        R.string.activity_account_detail_rename_empty);
                                return;
                            }
                            if (nickname.length() > 24) {
                                AppToast.show(activity,
                                        R.string.activity_account_detail_rename_too_long);
                                return;
                            }
                            if (nickname.equals(accountState.getAccountName())) {
                                AppToast.show(activity,
                                        R.string.activity_account_detail_rename_is_default);
                                return;
                            }
                            if (StorageUtil.isNicknameTaken(activity,
                                    accountState.getAccountAddr(), nickname)) {
                                AppToast.show(activity,
                                        R.string.activity_account_detail_rename_duplicate);
                                return;
                            }
                            StorageUtil.saveAccountNickname(activity,
                                    accountState.getAccountAddr(), nickname);
                            refresh();
                            AppToast.show(activity,
                                    R.string.activity_account_detail_rename_saved);
                        })
                .setNeutralButton(R.string.activity_account_detail_rename_reset,
                        (dialog, which) -> {
                            StorageUtil.removeAccountNickname(activity,
                                    accountState.getAccountAddr());
                            refresh();
                            AppToast.show(activity,
                                    R.string.activity_account_detail_rename_reset_done);
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void onAvatarPicked(Uri uri) {
        if (uri == null || TextUtils.isEmpty(pendingAvatarAddress)) {
            return;
        }
        String address = pendingAvatarAddress;
        pendingAvatarAddress = null;
        try {
            Bitmap original = MediaStore.Images.Media.getBitmap(
                    activity.getContentResolver(), uri);
            int size = Math.min(original.getWidth(), original.getHeight());
            int x = (original.getWidth() - size) / 2;
            int y = (original.getHeight() - size) / 2;
            Bitmap cropped = Bitmap.createBitmap(original, x, y, size, size);
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, 512, 512, true);
            AvatarUtil.saveAvatar(activity, address, scaled);
            refresh();
            AppToast.show(activity, R.string.activity_account_detail_avatar_saved);
        } catch (Exception e) {
            AppToast.show(activity, R.string.activity_account_detail_avatar_failed);
        }
    }

    private void renderHiddenAccountsSection(List<ReturnAccountState> hiddenAccounts) {
        RelativeLayout header = new RelativeLayout(activity);
        header.setLayoutParams(new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT));
        header.setPadding(dp(16), dp(16), dp(16), dp(16));
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);
        header.setBackgroundColor(activity.getResources().getColor(R.color.grey_light));

        TextView title = new TextView(activity);
        String hiddenTitle = activity.getString(R.string.Hidden_Account, hiddenAccounts.size());
        title.setText(hiddenTitle);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTextColor(activity.getResources().getColor(R.color.grey_price_disable));
        RelativeLayout.LayoutParams titleParams = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT);
        titleParams.addRule(RelativeLayout.CENTER_VERTICAL);
        title.setLayoutParams(titleParams);
        title.setId(View.generateViewId());

        ImageView icon = new ImageView(activity);
        RelativeLayout.LayoutParams iconParams = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT);
        iconParams.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        iconParams.addRule(RelativeLayout.CENTER_VERTICAL);
        icon.setImageResource(hiddenAccountsExpanded
                ? R.drawable.up_circle
                : R.drawable.right);
        icon.setId(View.generateViewId());
        icon.setLayoutParams(iconParams);

        header.addView(title);
        header.addView(icon);
        header.setOnClickListener(v -> {
            hiddenAccountsExpanded = !hiddenAccountsExpanded;
            refresh();
        });
        container.addView(header);

        if (hiddenAccountsExpanded) {
            LinearLayout hiddenContainer = new LinearLayout(activity);
            hiddenContainer.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            hiddenContainer.setOrientation(LinearLayout.VERTICAL);
            for (ReturnAccountState accountState : hiddenAccounts) {
                renderAccountItem(accountState, true);
            }
            container.addView(hiddenContainer);
        }
    }

    private void toggleAccountVisibility(ReturnAccountState accountState) {
        String hiddenAccountsStr = getHiddenAccounts();
        Set<String> hiddenAccounts = new HashSet<>();
        if (!TextUtils.isEmpty(hiddenAccountsStr)) {
            hiddenAccounts.addAll(Arrays.asList(hiddenAccountsStr.split(";")));
        }

        String address = accountState.getAccountAddr();
        if (hiddenAccounts.contains(address)) {
            hiddenAccounts.remove(address);
            accountState.setHidden(false);
        } else {
            hiddenAccounts.add(address);
            accountState.setHidden(true);
        }
        saveHiddenAccounts(hiddenAccounts);
        refresh();
    }

    private String getHiddenAccounts() {
        SharedPreferences settings =
                activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return settings.getString(PREF_HIDDEN_ACCOUNTS, "");
    }

    private void saveHiddenAccounts(Set<String> hiddenAccounts) {
        SharedPreferences sharedPreferences =
                activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = sharedPreferences.edit();
        StringBuilder sb = new StringBuilder();
        for (String address : hiddenAccounts) {
            if (sb.length() > 0) {
                sb.append(";");
            }
            sb.append(address);
        }
        editor.putString(PREF_HIDDEN_ACCOUNTS, sb.toString());
        editor.apply();
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                activity.getResources().getDisplayMetrics());
    }
}
