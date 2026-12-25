package com.example.brokerfi.nft;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.brokerfi.R;
import com.example.brokerfi.nft.adapter.NFTAdapter;
import com.example.brokerfi.main.menu.NavigationHelper;
import com.example.brokerfi.nft.model.NFT;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;


import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.example.brokerfi.core.storage.StorageUtil;
import com.example.brokerfi.main.MainActivity;
import com.example.brokerfi.send.SendActivity;


public class BuyNFTsActivity extends AppCompatActivity{

    private ImageView menu;
    private ImageView notificationBtn;
    private RelativeLayout action_bar;
    private NavigationHelper navigationHelper;
    private RecyclerView recyclerView;
    private NFTAdapter adapter;
    private ImageView btn_buy_nfts;

    List<NFT> NFTData = new ArrayList<>();


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_buy_nfts);

        intView();
        intEvent();

        fetchListedNFTs();
        findViewById(R.id.dashedBorderView).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent();
                intent.setClass(BuyNFTsActivity.this, MainActivity.class);
                startActivity(intent);
            }
        });
    }
    private void intView() {
        menu = findViewById(R.id.menu);
        notificationBtn = findViewById(R.id.notificationBtn);
        action_bar = findViewById(R.id.action_bar);
        btn_buy_nfts = findViewById(R.id.btn_buy_nfts);
        recyclerView = findViewById(R.id.rv_nft_list);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new NFTAdapter(NFTData,true);
        recyclerView.setAdapter(adapter);
    }
    private void intEvent(){
        navigationHelper = new NavigationHelper(menu, action_bar,this,notificationBtn);

        // buy button
        btn_buy_nfts.setOnClickListener(view -> {
            NFT selected = adapter.getSelectedItem();

            if (selected == null) {
                Toast.makeText(this, R.string.buy_nfts_toast_select_nft_to_buy_first, Toast.LENGTH_SHORT).show();
                return;
            }

            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setView(R.layout.dialog_confirm)
                    .create();

            dialog.setOnShowListener(dialogInterface -> {
                TextView tv_title = dialog.findViewById(R.id.tv_title);
                TextView tvPriceLabel = dialog.findViewById((R.id.tv_price_label));
                EditText et_shares = dialog.findViewById(R.id.et_shares);
                EditText et_price = dialog.findViewById(R.id.et_price);
                Button btnConfirm = dialog.findViewById(R.id.btn_confirm);
                Button btnCancel = dialog.findViewById(R.id.btn_cancel);

                // Set reminder information
                tv_title.setText(R.string.Buy);
                // Modify label text
                tvPriceLabel.setText(R.string.nft_market_total_before_gas);

                // Show unit price and disable
                et_price.setText(R.string.buy_nfts_price_placeholder);
                btnConfirm.setEnabled(false);
                et_price.setEnabled(false);
                et_price.setTextColor(ContextCompat.getColor(this, R.color.grey_price_disable));
                et_price.setBackgroundResource(R.drawable.custom_edittext_border_disabled); // Use a custom background

                // Set up input monitoring and automatically generate total price based on the number of copies.
                et_shares.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void afterTextChanged(Editable shares) {
                        String input = shares.toString().trim();

                        // Empty input handling
                        if (input.isEmpty()) {
                            et_price.setText(R.string.buy_nfts_price_placeholder);
                            btnConfirm.setEnabled(false);
                            return;
                        }

                        try {
                            BigInteger s = new BigInteger(input);

                            // Determine the shares input format
                            if (s.compareTo(BigInteger.ONE) < 0) {
                                et_shares.setError(getString(R.string.buy_nfts_error_1));
                                et_price.setText(R.string.buy_nfts_price_placeholder);
                                btnConfirm.setEnabled(false);
                                Toast.makeText(BuyNFTsActivity.this, R.string.buy_nfts_toast_1, Toast.LENGTH_SHORT).show();
                                return;
                            }

                            if (s.compareTo(selected.getShares()) > 0) {
                                et_shares.setError(getString(R.string.buy_nfts_toast_exceeds_shares));
                                et_price.setText(R.string.buy_nfts_price_placeholder);
                                btnConfirm.setEnabled(false);
                                Toast.makeText(BuyNFTsActivity.this, R.string.buy_nfts_toast_exceeds_shares, Toast.LENGTH_SHORT).show();
                                return;
                            }
                            BigInteger total = selected.getPrice().multiply(s);
                            String displayText = getString(R.string.buy_nfts_price_bkc,
                                    NftMarketplaceClient.formatBkc(total));
                            et_price.setText(displayText);
                            btnConfirm.setEnabled(true);

                        } catch (NumberFormatException e) {
                            et_price.setText(R.string.buy_nfts_price_placeholder);
                            btnConfirm.setEnabled(false);
                        }
                    }

                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}
                });
                btnConfirm.setOnClickListener(v -> {
                    String s = et_shares.getText().toString();
                    if (s.isEmpty()) {
                        Toast.makeText(this, R.string.buy_nfts_toast_2, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    try {
                        BigInteger shareValue = new BigInteger(s);
                        BigInteger totalPrice = selected.getPrice().multiply(shareValue);
                        String data = NftAbi.buy(selected.getListingId(), shareValue);
                        NftTransaction.send(this, NftMarketplaceClient.Target.MARKET, data, totalPrice, null,
                                R.string.Buy, getString(R.string.nft_buy_detail, shareValue.toString(), selected.getName()),
                                R.string.buy_nfts_toast_13, R.string.buy_nfts_toast_14,
                                this::fetchListedNFTs, btn_buy_nfts);
                        adapter.clearSelection();
                        dialog.dismiss();

                    } catch (NumberFormatException e) {
                        Toast.makeText(this, R.string.buy_nfts_toast_4, Toast.LENGTH_SHORT).show();
                        adapter.clearSelection();
                        dialog.dismiss();
                        return;
                    }
                });

                btnCancel.setOnClickListener(v -> {
                    Toast.makeText(this, R.string.buy_nfts_toast_5, Toast.LENGTH_SHORT).show();
                    adapter.clearSelection();
                    dialog.dismiss();
                });
            });
            dialog.show();
            dialog.getWindow().setDimAmount(0.5f);
        });
    }

    private void fetchListedNFTs() {
        if (!NftMarketplaceClient.isConfigured()) {
            Toast.makeText(this, R.string.nft_market_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        String owner = NftMarketplaceClient.account(StorageUtil.getCurrentPrivatekey(this));
        new Thread(() -> {
            try (NftMarketplaceClient client = new NftMarketplaceClient()) {
                List<NFT> items = client.marketListings(owner);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) {
                        return;
                    }
                    adapter.clearSelection();
                    NFTData.clear();
                    NFTData.addAll(items);
                    adapter.notifyDataSetChanged();
                    if (items.isEmpty()) {
                        Toast.makeText(this, R.string.buy_nfts_toast_no_nft_data, Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                Log.w("BuyNFTsActivity", "NFT listings load failed", e);
                runOnUiThread(() -> Toast.makeText(this, R.string.nft_market_load_failed,
                        Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        IntentResult intentResult = IntentIntegrator.parseActivityResult(
                requestCode,resultCode,data
        );
        if (intentResult != null && intentResult.getContents() != null){
            String scannedData = intentResult.getContents();
            Intent intent = new Intent(this,SendActivity.class);
            intent.putExtra("scannedData",scannedData);
            startActivity(intent);

        }
    }
}
