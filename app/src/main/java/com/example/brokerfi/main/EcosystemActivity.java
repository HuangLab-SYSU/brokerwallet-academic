package com.example.brokerfi.main;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.brokerfi.common.ui.AppToast;
import com.example.brokerfi.R;
import com.example.brokerfi.brokerfi.BrokerActivity;
import com.example.brokerfi.core.security.SecurityUtil;
import com.example.brokerfi.core.storage.StorageUtil;
import com.example.brokerfi.faucet.FaucetActivity;
import com.example.brokerfi.medal.MedalRankingActivity;
import com.example.brokerfi.news.NewsActivity;
import com.example.brokerfi.nft.NFTMainActivity;
import com.example.brokerfi.swap.BrokerLiquidityActivity;
import com.example.brokerfi.xc.CommunityActivity;

/** 生态页：BrokerFi / NFT / DAO / News / Community / Faucet。 */
public class EcosystemActivity extends AppCompatActivity {

    private static final String PREFS_SECTIONS = "ecosystem_sections";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ecosystem);

        findViewById(R.id.eco_back).setOnClickListener(view -> finish());

        setupSection(R.id.eco_section_defi_header,
                R.id.eco_section_defi_chevron,
                R.id.eco_section_defi_container,
                "defi_open");
        setupSection(R.id.eco_section_nft_header,
                R.id.eco_section_nft_chevron,
                R.id.eco_section_nft_container,
                "nft_open");
        setupSection(R.id.eco_section_community_header,
                R.id.eco_section_community_chevron,
                R.id.eco_section_community_container,
                "community_open");

        findViewById(R.id.eco_brokerfi).setOnClickListener(view -> {
            if (!hasUsableAccount()) {
                return;
            }
            startActivity(new Intent(this, BrokerActivity.class));
        });

        findViewById(R.id.eco_liquidity).setOnClickListener(view -> {
            if (!hasUsableAccount()) {
                return;
            }
            startActivity(new Intent(this, BrokerLiquidityActivity.class));
        });

        findViewById(R.id.eco_nft).setOnClickListener(view -> {
            if (!hasUsableAccount()) {
                return;
            }
            startActivity(new Intent(this, NFTMainActivity.class));
        });

        findViewById(R.id.eco_dao).setOnClickListener(view -> {
            if (!hasUsableAccount()) {
                return;
            }
            startActivity(new Intent(this, MedalRankingActivity.class));
        });

        findViewById(R.id.eco_news).setOnClickListener(view ->
                startActivity(new Intent(this, NewsActivity.class)));

        findViewById(R.id.eco_community).setOnClickListener(view ->
                startActivity(new Intent(this, CommunityActivity.class)));

        findViewById(R.id.eco_faucet).setOnClickListener(view -> {
            if (!hasUsableAccount()) {
                return;
            }
            startActivity(new Intent(this, FaucetActivity.class));
        });
    }

    /**
     * 分区展开 / 收起，状态保存在本地，下次进入保持用户的选择。
     */
    private void setupSection(int headerId, int chevronId, int containerId, String key) {
        View header = findViewById(headerId);
        ImageView chevron = findViewById(chevronId);
        View container = findViewById(containerId);

        boolean open = getSharedPreferences(PREFS_SECTIONS, MODE_PRIVATE)
                .getBoolean(key, true);
        container.setVisibility(open ? View.VISIBLE : View.GONE);
        chevron.setRotation(open ? 90f : 0f);

        header.setOnClickListener(v -> {
            boolean nowOpen = container.getVisibility() != View.VISIBLE;
            container.setVisibility(nowOpen ? View.VISIBLE : View.GONE);
            chevron.animate()
                    .rotation(nowOpen ? 90f : 0f)
                    .setDuration(150L)
                    .start();
            SharedPreferences.Editor editor = getSharedPreferences(
                    PREFS_SECTIONS, MODE_PRIVATE).edit();
            editor.putBoolean(key, nowOpen);
            editor.apply();
        });
    }

    private boolean hasUsableAccount() {
        if (!SecurityUtil.isNewPrivateKeyFormat(
                StorageUtil.getCurrentPrivatekey(this))) {
            AppToast.show(this, R.string.activity_main_old_account_required);
            return false;
        }
        return true;
    }
}
