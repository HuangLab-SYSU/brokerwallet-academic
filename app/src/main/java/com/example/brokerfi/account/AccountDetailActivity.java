package com.example.brokerfi.account;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.brokerfi.R;
import com.example.brokerfi.common.ui.AppToast;
import com.example.brokerfi.core.blockchain.ChainAddressUtil;
import com.example.brokerfi.core.storage.StorageUtil;
import com.example.brokerfi.core.util.AvatarUtil;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.journeyapps.barcodescanner.BarcodeEncoder;

public class AccountDetailActivity extends AppCompatActivity {

    private TextView accountNameTextView;
    private ImageView qrCodeImageView;
    private TextView addressTextView;
    private Button showPrivateKeyBtn;
    private ImageView avatarImageView;
    private ImageView renameAccountIcon;
    private ImageView copyAddressIcon;
    private View changeAvatarIcon;

    private int qrcode_height;
    private boolean hasExecuted = false;
    private String accountIndex;
    private String accountAddress;
    private String accountName;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_account_detail);

        accountIndex = getIntent().getStringExtra("accountIndex");
        accountAddress = getIntent().getStringExtra("accountAddress");
        accountName = getIntent().getStringExtra("accountName");

        intView();
        intEvent();
    }

    private void intView() {
        accountNameTextView = findViewById(R.id.accountName);
        qrCodeImageView = findViewById(R.id.qrCodeImageView);
        addressTextView = findViewById(R.id.addressTextView);
        showPrivateKeyBtn = findViewById(R.id.showPrivateKeyBtn);
        avatarImageView = findViewById(R.id.avatarImageView);
        renameAccountIcon = findViewById(R.id.renameAccountIcon);
        copyAddressIcon = findViewById(R.id.copyAddressIcon);
        changeAvatarIcon = findViewById(R.id.changeAvatarIcon);

        findViewById(R.id.detail_back).setOnClickListener(v -> finish());
    }

    private void intEvent() {
        String nickname = StorageUtil.getAccountNickname(this, accountAddress);
        accountNameTextView.setText(nickname != null ? nickname : accountName);
        refreshAvatar();
        addressTextView.setText(ChainAddressUtil.displayAddress(accountAddress));

        ViewTreeObserver vto = qrCodeImageView.getViewTreeObserver();
        vto.addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                if (!hasExecuted) {
                    qrCodeImageView.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    qrcode_height = qrCodeImageView.getWidth();
                    hasExecuted = true;
                    generateQRCode();
                }
            }
        });

        copyAddressIcon.setOnClickListener(view -> {
            ClipboardManager clipboard =
                    (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("Account Address",
                    ChainAddressUtil.displayAddress(accountAddress));
            clipboard.setPrimaryClip(clip);
            AppToast.show(this, R.string.account_detail_toast_address_copied);
        });

        renameAccountIcon.setOnClickListener(view -> showRenameDialog());
        changeAvatarIcon.setOnClickListener(view -> showAvatarDialog());

        showPrivateKeyBtn.setOnClickListener(view -> {
            Intent intent = new Intent(AccountDetailActivity.this,
                    ConfirmPasswordActivity.class);
            intent.putExtra("accountIndex", accountIndex);
            startActivity(intent);
        });
    }

    private void showRenameDialog() {
        final EditText input = new EditText(this);
        input.setHint(R.string.activity_account_detail_rename_hint);
        String current = StorageUtil.getAccountNickname(this, accountAddress);
        input.setText(current != null ? current : accountName);
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(this)
                .setTitle(R.string.activity_account_detail_rename_title)
                .setView(input)
                .setPositiveButton(R.string.activity_account_detail_rename_save,
                        (dialog, which) -> {
                            String nickname = input.getText().toString().trim();
                            if (nickname.isEmpty()) {
                                AppToast.show(this,
                                        R.string.activity_account_detail_rename_empty);
                                return;
                            }
                            if (nickname.length() > 24) {
                                AppToast.show(this,
                                        R.string.activity_account_detail_rename_too_long);
                                return;
                            }
                            if (nickname.equals(accountName)) {
                                AppToast.show(this,
                                        R.string.activity_account_detail_rename_is_default);
                                return;
                            }
                            if (StorageUtil.isNicknameTaken(this, accountAddress, nickname)) {
                                AppToast.show(this,
                                        R.string.activity_account_detail_rename_duplicate);
                                return;
                            }
                            StorageUtil.saveAccountNickname(this, accountAddress, nickname);
                            accountNameTextView.setText(nickname);
                            AppToast.show(this,
                                    R.string.activity_account_detail_rename_saved);
                        })
                .setNeutralButton(R.string.activity_account_detail_rename_reset,
                        (dialog, which) -> {
                            StorageUtil.removeAccountNickname(this, accountAddress);
                            accountNameTextView.setText(accountName);
                            AppToast.show(this,
                                    R.string.activity_account_detail_rename_reset_done);
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showAvatarDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.activity_account_detail_avatar_title)
                .setItems(new CharSequence[]{
                        getString(R.string.activity_account_detail_avatar_choose),
                        getString(R.string.activity_account_detail_avatar_reset)
                }, (dialog, which) -> {
                    if (which == 0) {
                        galleryLauncher.launch("image/*");
                    } else {
                        AvatarUtil.removeAvatar(this, accountAddress);
                        refreshAvatar();
                        AppToast.show(this,
                                R.string.activity_account_detail_avatar_reset_done);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void refreshAvatar() {
        int avatarSize = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 100, getResources().getDisplayMetrics());
        avatarImageView.setImageBitmap(
                AvatarUtil.loadAvatar(this, accountAddress, avatarSize));
    }

    private final ActivityResultLauncher<String> galleryLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) {
                    startImageCrop(uri);
                }
            });

    private void startImageCrop(Uri sourceUri) {
        try {
            Bitmap original = MediaStore.Images.Media.getBitmap(
                    getContentResolver(), sourceUri);
            int w = original.getWidth();
            int h = original.getHeight();
            int size = Math.min(w, h);
            int x = (w - size) / 2;
            int y = (h - size) / 2;
            Bitmap cropped = Bitmap.createBitmap(original, x, y, size, size);
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, 512, 512, true);
            AvatarUtil.saveAvatar(this, accountAddress, scaled);
            refreshAvatar();
            AppToast.show(this, R.string.activity_account_detail_avatar_saved);
        } catch (Exception e) {
            AppToast.show(this, R.string.activity_account_detail_avatar_failed);
        }
    }

    private void generateQRCode() {
        try {
            MultiFormatWriter writer = new MultiFormatWriter();
            BitMatrix matrix = writer.encode(
                    ChainAddressUtil.displayAddress(accountAddress),
                    BarcodeFormat.QR_CODE, qrcode_height, qrcode_height);
            BarcodeEncoder encoder = new BarcodeEncoder();
            Bitmap bitmap = encoder.createBitmap(matrix);
            qrCodeImageView.setImageBitmap(bitmap);
        } catch (WriterException e) {
            e.printStackTrace();
        }
    }
}
