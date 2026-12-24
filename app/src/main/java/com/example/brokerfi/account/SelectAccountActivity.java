package com.example.brokerfi.account;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.brokerfi.R;
import com.example.brokerfi.main.MainActivity;
import com.example.brokerfi.main.menu.NavigationHelper;
import com.example.brokerfi.send.SendActivity;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

/**
 * 账户页（从菜单进入）。账户列表本身由 AccountListController 渲染，
 * 与首页展开面板共用同一套逻辑。
 */
public class SelectAccountActivity extends AppCompatActivity {

    public static volatile boolean flag2 = true;

    private ImageView menu;
    private ImageView notificationBtn;
    private RelativeLayout action_bar;
    private Button btn_add;
    private Button btn_add2;
    private Button btn_export_private_key;

    private NavigationHelper navigationHelper;
    private AccountListController accountListController;

    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshTick = new Runnable() {
        @Override
        public void run() {
            if (accountListController != null) {
                accountListController.refresh();
            }
            refreshHandler.postDelayed(this, 20000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_select_account);

        LinearLayout acclinear = findViewById(R.id.acclinear);
        acclinear.removeAllViews();

        intView();
        intEvent();

        findViewById(R.id.dashedBorderView).setOnClickListener(v -> {
            Intent intent = new Intent();
            intent.setClass(SelectAccountActivity.this, MainActivity.class);
            startActivity(intent);
        });

        accountListController = new AccountListController(this, acclinear,
                (accountIndex, address) -> {
                    // 选中状态已由 controller 保存；账户页保持原行为，不自动离开
                });
        accountListController.refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshHandler.removeCallbacks(refreshTick);
        refreshHandler.postDelayed(refreshTick, 20000L);
    }

    @Override
    protected void onPause() {
        refreshHandler.removeCallbacks(refreshTick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        refreshHandler.removeCallbacksAndMessages(null);
        if (accountListController != null) {
            accountListController.destroy();
        }
        super.onDestroy();
    }

    private void intView() {
        menu = findViewById(R.id.menu);
        notificationBtn = findViewById(R.id.notificationBtn);
        action_bar = findViewById(R.id.action_bar);
        btn_add = findViewById(R.id.btn_add);
        btn_add2 = findViewById(R.id.btn_add2);
        btn_export_private_key = findViewById(R.id.btn_export_private_key);
    }

    private void intEvent() {
        navigationHelper = new NavigationHelper(menu, action_bar, this, notificationBtn);

        btn_add.setOnClickListener(view -> {
            Intent intent = new Intent();
            intent.setClass(SelectAccountActivity.this, AddAccountActivity.class);
            startActivity(intent);
        });
        btn_add2.setOnClickListener(view -> {
            Intent intent = new Intent();
            intent.setClass(SelectAccountActivity.this, GenerateAccountActivity.class);
            startActivity(intent);
        });
        btn_export_private_key.setOnClickListener(view -> {
            Intent intent = new Intent();
            intent.setClass(SelectAccountActivity.this, ExportPrivateKeyActivity.class);
            startActivity(intent);
        });
    }

    /**
     * activity_select_account.xml 里的占位行仍带着 android:onClick，
     * 保留这个空实现避免占位行在列表刷新前被点击时崩溃。
     */
    public void onRelativeLayoutClick(View view) {
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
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
        } else if (accountListController != null
                && accountListController.isHiddenExpanded()) {
            accountListController.collapseHidden();
        } else {
            super.onBackPressed();
        }
    }
}
