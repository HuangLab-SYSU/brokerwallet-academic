package com.example.brokerfi.nft;

import android.content.Context;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.brokerfi.R;
import com.example.brokerfi.core.storage.StorageUtil;

import org.web3j.protocol.core.methods.response.TransactionReceipt;
import org.web3j.utils.Numeric;

import java.math.BigInteger;

final class NftTransaction {
    private NftTransaction() {}

    static void send(AppCompatActivity activity, NftMarketplaceClient.Target target,
            String data, BigInteger value, BigInteger gasLimit, int title, String detail,
            int successMessage, int failureMessage, Runnable onSuccess, View... actions) {
        if (!NftMarketplaceClient.isConfigured()) {
            Toast.makeText(activity, R.string.nft_market_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        for (View action : actions) {
            if (!action.isEnabled()) {
                return;
            }
        }
        String privateKey = StorageUtil.getCurrentPrivatekey(activity);
        setEnabled(false, actions);
        new Thread(() -> {
            try (NftMarketplaceClient client = new NftMarketplaceClient()) {
                NftMarketplaceClient.Quote quote = client.quote(
                        NftMarketplaceClient.account(privateKey), target, data, value, gasLimit);
                activity.runOnUiThread(() -> {
                    if (!active(activity)) {
                        return;
                    }
                    String amounts = formatAmounts(activity, quote);
                    String message = detail.isEmpty() ? amounts : detail + "\n\n" + amounts;
                    new AlertDialog.Builder(activity).setTitle(title)
                            .setMessage(message)
                            .setPositiveButton(R.string.nft_tx_confirm,
                                    (dialog, which) -> broadcast(activity, privateKey, data, quote,
                                            successMessage, failureMessage, onSuccess, actions))
                            .setNegativeButton(android.R.string.cancel,
                                    (dialog, which) -> setEnabled(true, actions))
                            .setOnCancelListener(dialog -> setEnabled(true, actions))
                            .show();
                });
            } catch (Exception e) {
                Log.w("NftTransaction", "NFT transaction estimate failed", e);
                activity.runOnUiThread(() -> {
                    if (active(activity)) {
                        setEnabled(true, actions);
                        Toast.makeText(activity, R.string.nft_tx_estimate_failed, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    static String formatAmounts(Context context, NftMarketplaceClient.Quote quote) {
        String fee = context.getString(R.string.nft_tx_max_fee,
                NftMarketplaceClient.formatBkc(quote.gasPrice.multiply(quote.gasLimit)));
        if (quote.value.signum() == 0) return fee;
        return context.getString(R.string.nft_tx_payment, NftMarketplaceClient.formatBkc(quote.value))
                + "\n" + fee;
    }

    private static void broadcast(AppCompatActivity activity, String privateKey, String data,
            NftMarketplaceClient.Quote quote, int successMessage, int failureMessage,
            Runnable onSuccess, View[] actions) {
        new Thread(() -> {
            String hash = null;
            TransactionReceipt receipt = null;
            try (NftMarketplaceClient client = new NftMarketplaceClient()) {
                hash = client.submit(privateKey, data, quote);
                receipt = client.waitForReceipt(hash, NftMarketplaceClient.account(privateKey), data, quote);
            } catch (Exception e) {
                Log.w("NftTransaction", "Could not confirm NFT transaction", e);
            }
            String submittedHash = hash;
            TransactionReceipt result = receipt;
            activity.runOnUiThread(() -> {
                if (!active(activity)) {
                    return;
                }
                setEnabled(true, actions);
                if (result == null && submittedHash != null) {
                    Toast.makeText(activity, activity.getString(R.string.nft_market_pending, submittedHash),
                            Toast.LENGTH_LONG).show();
                } else if (result != null && result.isStatusOK()) {
                    String effective = result.getEffectiveGasPrice();
                    BigInteger gasPrice = effective == null ? quote.gasPrice : Numeric.decodeQuantity(effective);
                    BigInteger fee = result.getGasUsed().multiply(gasPrice);
                    Toast.makeText(activity, activity.getString(R.string.nft_tx_success_with_fee,
                            activity.getString(successMessage), NftMarketplaceClient.formatBkc(fee)),
                            Toast.LENGTH_LONG).show();
                    onSuccess.run();
                } else {
                    Toast.makeText(activity, failureMessage, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private static boolean active(AppCompatActivity activity) {
        return !activity.isDestroyed() && !activity.isFinishing();
    }

    private static void setEnabled(boolean enabled, View[] actions) {
        for (View action : actions) {
            action.setEnabled(enabled);
        }
    }
}
