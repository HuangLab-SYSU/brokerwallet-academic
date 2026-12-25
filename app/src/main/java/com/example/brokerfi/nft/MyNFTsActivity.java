package com.example.brokerfi.nft;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.brokerfi.R;
import com.example.brokerfi.core.storage.StorageUtil;
import com.example.brokerfi.main.MainActivity;
import com.example.brokerfi.main.menu.NavigationHelper;
import com.example.brokerfi.nft.adapter.NFTAdapter;
import com.example.brokerfi.nft.model.NFT;
import com.example.brokerfi.send.SendActivity;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

public class MyNFTsActivity extends AppCompatActivity {
    private final List<NFT> items = new ArrayList<>();
    private NFTAdapter adapter;
    private View sell;
    private View cancelListing;
    private View transfer;
    private View withdraw;
    private TextView proceedsLabel;
    private BigInteger proceeds;
    private boolean loading;
    private View[] actions;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_nfts);
        new NavigationHelper(findViewById(R.id.menu), findViewById(R.id.action_bar),
                this, findViewById(R.id.notificationBtn));
        findViewById(R.id.dashedBorderView).setOnClickListener(v ->
                startActivity(new Intent(this, MainActivity.class)));

        RecyclerView recycler = findViewById(R.id.rv_nft_list);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        adapter = new NFTAdapter(items, false);
        recycler.setAdapter(adapter);

        sell = findViewById(R.id.btn_list);
        cancelListing = findViewById(R.id.btn_unlist);
        transfer = findViewById(R.id.btn_nft_transfer);
        withdraw = findViewById(R.id.btn_nft_withdraw);
        actions = new View[]{sell, cancelListing, transfer, withdraw};
        proceedsLabel = findViewById(R.id.tv_nft_proceeds);
        sell.setOnClickListener(v -> withSelected(false, this::authorizeListing));
        cancelListing.setOnClickListener(v -> withSelected(true, this::unlist));
        transfer.setOnClickListener(v -> withSelected(false, this::showTransfer));
        withdraw.setOnClickListener(v -> withdraw());
        fetchMyNFTs();
    }

    private interface SelectedAction {
        void run(NFT selected);
    }

    private void withSelected(boolean mustBeListed, SelectedAction action) {
        NFT selected = adapter.getSelectedItem();
        if (loading || selected == null || selected.isListed() != mustBeListed) {
            Toast.makeText(this, mustBeListed ? R.string.my_nfts_toast_select_unlist_nft
                    : R.string.nft_select_available, Toast.LENGTH_SHORT).show();
            return;
        }
        action.run(selected);
    }

    private void authorizeListing(NFT selected) {
        loading = true;
        String owner = NftMarketplaceClient.account(StorageUtil.getCurrentPrivatekey(this));
        new Thread(() -> {
            try (NftMarketplaceClient client = new NftMarketplaceClient()) {
                boolean approved = client.isApproved(owner);
                String market = client.marketAddress();
                runOnUiThread(() -> {
                    loading = false;
                    if (!active()) return;
                    if (approved) {
                        showListing(selected);
                    } else {
                        NftTransaction.send(this, NftMarketplaceClient.Target.COLLECTION, NftAbi.approve(market),
                                BigInteger.ZERO, null, R.string.nft_approve_market,
                                getString(R.string.nft_approve_market_detail, market),
                                R.string.nft_approval_success, R.string.nft_approval_failed,
                                () -> showListing(selected), actions);
                    }
                });
            } catch (Exception e) {
                loadFailed(e);
            }
        }).start();
    }

    private void showListing(NFT selected) {
        AlertDialog dialog = new AlertDialog.Builder(this).setView(R.layout.dialog_confirm).create();
        dialog.setOnShowListener(shown -> {
            TextView title = dialog.findViewById(R.id.tv_title);
            title.setText(R.string.my_nfts_list);
            EditText shares = dialog.findViewById(R.id.et_shares);
            EditText price = dialog.findViewById(R.id.et_price);
            Button confirm = dialog.findViewById(R.id.btn_confirm);
            confirm.setOnClickListener(v -> {
                BigInteger quantity = quantity(shares, selected);
                if (quantity == null) return;
                try {
                    BigInteger unitPrice = NftMarketplaceClient.parseBkc(price.getText().toString().trim());
                    if (unitPrice.signum() <= 0 || unitPrice.multiply(quantity).bitLength() > 256) {
                        throw new NumberFormatException("Invalid unit price");
                    }
                    dialog.dismiss();
                    transact(NftMarketplaceClient.Target.MARKET, NftAbi.list(selected.getId(), quantity, unitPrice),
                            R.string.my_nfts_list, getString(R.string.nft_list_detail, quantity.toString(),
                                    selected.getName(), NftMarketplaceClient.formatBkc(unitPrice)),
                            R.string.my_nfts_toast_list_successful, R.string.my_nfts_toast_list_failed);
                } catch (NumberFormatException | ArithmeticException e) {
                    price.setError(getString(R.string.my_nfts_toast_enter_valid_number));
                }
            });
            dialog.findViewById(R.id.btn_cancel).setOnClickListener(v -> dialog.dismiss());
        });
        dialog.show();
    }

    private void unlist(NFT selected) {
        transact(NftMarketplaceClient.Target.MARKET, NftAbi.unlist(selected.getListingId()),
                R.string.activity_my_nfts_take_down,
                getString(R.string.nft_cancel_detail, selected.getShares().toString(), selected.getName()),
                R.string.my_nfts_toast_unlist_successful, R.string.my_nfts_toast_unlist_failed);
    }

    private void showTransfer(NFT selected) {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(24 * getResources().getDisplayMetrics().density);
        fields.setPadding(inset, 0, inset, 0);

        EditText recipient = new EditText(this);
        recipient.setId(R.id.nft_recipient_address);
        recipient.setSingleLine();
        recipient.setHint(R.string.nft_recipient);
        recipient.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        fields.addView(recipient);
        EditText shares = new EditText(this);
        shares.setId(R.id.nft_transfer_quantity);
        shares.setHint(R.string.activity_my_nfts_shares);
        shares.setInputType(InputType.TYPE_CLASS_NUMBER);
        fields.addView(shares);

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.nft_transfer)
                .setView(fields).setPositiveButton(R.string.nft_tx_confirm, null)
                .setNegativeButton(android.R.string.cancel, null).create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String address = recipient.getText().toString().trim();
            String owner = NftMarketplaceClient.account(StorageUtil.getCurrentPrivatekey(this));
            if (!NftMarketplaceClient.validRecipient(address) || address.equalsIgnoreCase(owner)) {
                recipient.setError(getString(R.string.nft_invalid_recipient));
                return;
            }
            BigInteger quantity = quantity(shares, selected);
            if (quantity == null) return;
            dialog.dismiss();
            transact(NftMarketplaceClient.Target.COLLECTION,
                    NftAbi.transfer(owner, address, selected.getId(), quantity),
                    R.string.nft_transfer,
                    getString(R.string.nft_transfer_detail, quantity.toString(), selected.getName(), address),
                    R.string.nft_transfer_success, R.string.nft_transfer_failed);
        }));
        dialog.show();
    }

    private BigInteger quantity(EditText field, NFT selected) {
        try {
            BigInteger quantity = new BigInteger(field.getText().toString().trim());
            if (quantity.signum() > 0 && quantity.compareTo(selected.getShares()) <= 0) {
                return quantity;
            }
        } catch (NumberFormatException ignored) {
            // Display the same quantity validation message below.
        }
        field.setError(getString(R.string.nft_invalid_quantity, selected.getShares().toString()));
        return null;
    }

    private void withdraw() {
        if (loading || proceeds == null || proceeds.signum() == 0) {
            Toast.makeText(this, R.string.nft_no_proceeds, Toast.LENGTH_SHORT).show();
            return;
        }
        String owner = NftMarketplaceClient.account(StorageUtil.getCurrentPrivatekey(this));
        transact(NftMarketplaceClient.Target.MARKET, NftAbi.withdraw(owner), R.string.nft_withdraw,
                getString(R.string.nft_withdraw_detail, NftMarketplaceClient.formatBkc(proceeds), owner),
                R.string.nft_withdraw_success, R.string.nft_withdraw_failed);
    }

    private void transact(NftMarketplaceClient.Target target, String data, int title, String detail,
            int success, int failure) {
        NftTransaction.send(this, target, data, BigInteger.ZERO, null,
                title, detail, success, failure, this::fetchMyNFTs, actions);
    }

    private void fetchMyNFTs() {
        if (!NftMarketplaceClient.isConfigured()) {
            Toast.makeText(this, R.string.nft_market_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        loading = true;
        String owner = NftMarketplaceClient.account(StorageUtil.getCurrentPrivatekey(this));
        new Thread(() -> {
            try (NftMarketplaceClient client = new NftMarketplaceClient()) {
                NftMarketplaceClient.Inventory inventory = client.inventory(owner);
                runOnUiThread(() -> {
                    loading = false;
                    if (!active()) return;
                    adapter.clearSelection();
                    items.clear();
                    items.addAll(inventory.items);
                    if (items.isEmpty() && inventory.proceeds.signum() == 0) {
                        Toast.makeText(this, R.string.buy_nfts_toast_no_nft_data, Toast.LENGTH_SHORT).show();
                    }
                    adapter.notifyDataSetChanged();
                    proceeds = inventory.proceeds;
                    proceedsLabel.setText(getString(R.string.nft_proceeds,
                            NftMarketplaceClient.formatBkc(proceeds)));
                });
            } catch (Exception e) {
                loadFailed(e);
            }
        }).start();
    }

    private void loadFailed(Exception e) {
        Log.w("MyNFTsActivity", "NFT account read failed", e);
        runOnUiThread(() -> {
            loading = false;
            if (active()) {
                Toast.makeText(this, R.string.nft_market_load_failed, Toast.LENGTH_LONG).show();
            }
        });
    }

    private boolean active() {
        return !isDestroyed() && !isFinishing();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (result != null && result.getContents() != null) {
            Intent intent = new Intent(this, SendActivity.class);
            intent.putExtra("scannedData", result.getContents());
            startActivity(intent);
        }
    }
}
