package com.example.brokerfi.nft;

import androidx.appcompat.app.AppCompatActivity;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;


import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;


import android.widget.RelativeLayout;
import android.widget.EditText;


import com.example.brokerfi.R;
import com.example.brokerfi.main.menu.NavigationHelper;


import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import java.math.BigInteger;


import com.example.brokerfi.main.MainActivity;



public class MintActivity extends AppCompatActivity {

    private static final int MAX_PREVIEW_EDGE = 256;
    private static final int MAX_INLINE_IMAGE_BYTES = 8 * 1024;
    private ImageView menu;
    private ImageView notificationBtn;
    private RelativeLayout action_bar;

    private EditText edt_nft_name, edt_shares, edt_gas;

    private NavigationHelper navigationHelper;
    private Button btn_doCamera, btn_doFile, btn_cancel, btn_mint;

    private Uri imageUri;
    private Uri cameraOutputUri;
    private ImageView uploadView;


    private static final int PERMISSION_CAMERA = 2001;
    private static final int PERMISSION_STORAGE = 2002;
    private static final String STATE_SELECTED_IMAGE = "selectedImage";
    private static final String STATE_CAMERA_OUTPUT = "cameraOutput";

    private ActivityResultLauncher<Intent> cameraLauncher;
    private ActivityResultLauncher<Intent> galleryLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mint);
        initResultLaunchers();
        intView();
        intEvent();
        if (savedInstanceState != null) {
            String selectedImage = savedInstanceState.getString(STATE_SELECTED_IMAGE);
            if (selectedImage != null) {
                showSelectedImage(Uri.parse(selectedImage));
            }
            String cameraOutput = savedInstanceState.getString(STATE_CAMERA_OUTPUT);
            if (cameraOutput != null) {
                cameraOutputUri = Uri.parse(cameraOutput);
            }
        }
        findViewById(R.id.dashedBorderView).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent();
                intent.setClass(MintActivity.this, MainActivity.class);
                startActivity(intent);
            }
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (imageUri != null) {
            outState.putString(STATE_SELECTED_IMAGE, imageUri.toString());
        }
        if (cameraOutputUri != null) {
            outState.putString(STATE_CAMERA_OUTPUT, cameraOutputUri.toString());
        }
    }

    private void initResultLaunchers() {
        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK) {
                        showSelectedImage(cameraOutputUri);
                    }
                });
        galleryLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        showSelectedImage(result.getData().getData());
                    }
                });
    }

    private void intView() {
        menu = findViewById(R.id.menu);
        notificationBtn = findViewById(R.id.notificationBtn);
        action_bar = findViewById(R.id.action_bar);
        edt_nft_name = findViewById(R.id.edt_nft_name);
        edt_shares = findViewById(R.id.edt_shares);
        btn_doCamera = findViewById(R.id.btn_doCamera);
        btn_doFile = findViewById(R.id.btn_doFile);
        btn_cancel = findViewById(R.id.btn_cancel);
        btn_mint = findViewById(R.id.btn_mint);
        uploadView = findViewById(R.id.uploadIcon);
        edt_gas = findViewById(R.id.edt_gas);
    }

    private void intEvent() {
        navigationHelper = new NavigationHelper(menu, action_bar, this,notificationBtn);
        btn_doCamera.setOnClickListener(v -> handleCameraClick());
        btn_doFile.setOnClickListener(v -> handleGalleryClick());

        btn_cancel.setOnClickListener(view -> {
            Intent intent = new Intent();
            intent.setClass(MintActivity.this, NFTMainActivity.class);
            startActivity(intent);
        });

        btn_mint.setOnClickListener(v -> {
            String nftname = edt_nft_name.getText().toString().trim();
            String sharesStr = edt_shares.getText().toString();
            if (nftname.isEmpty()) {
                edt_nft_name.setError(getString(R.string.mint_error_required_field));
                edt_nft_name.requestFocus();
                Toast.makeText(MintActivity.this, R.string.mint_toast_enter_nft_name, Toast.LENGTH_SHORT).show();
                return;
            }
            if (sharesStr.isEmpty()) {
                edt_shares.setError(getString(R.string.mint_error_required_field));
                edt_shares.requestFocus();
                Toast.makeText(MintActivity.this, R.string.mint_toast_enter_total_nft_shares, Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                int share = Integer.parseInt(sharesStr);
                if (share < 1) {
                    edt_shares.setError(getString(R.string.buy_nfts_error_1));
                    Toast.makeText(MintActivity.this, R.string.buy_nfts_toast_1, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (share > 10000) {
                    edt_shares.setError(getString(R.string.mint_error_exceeds_maximum_limit));
                    Toast.makeText(MintActivity.this, R.string.mint_toast_maximum_10000_nft_shares, Toast.LENGTH_SHORT).show();
                    return;
                }
            } catch (NumberFormatException e) {
                edt_shares.setError(getString(R.string.mint_error_format_example_100));
                Toast.makeText(MintActivity.this, R.string.mint_toast_enter_valid_integer_shares, Toast.LENGTH_SHORT).show();
                return;
            }


            if (imageUri == null) {
                Toast.makeText(this, R.string.nft_mint_select_image, Toast.LENGTH_SHORT).show();
                return;
            }
            prepareMint(nftname, new BigInteger(sharesStr), edt_gas.getText().toString().trim(), imageUri);
        });
    }

    private Bitmap loadImage(Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 4;
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(stream, null, options);
            if (bitmap == null) {
                throw new IOException("Unable to decode NFT image");
            }
            return bitmap;
        }
    }

    private byte[] encodeImage(Uri selectedImage) throws IOException {
        Bitmap source = loadImage(selectedImage);
        Bitmap thumbnail = source;
        try {
            int edge = Math.max(source.getWidth(), source.getHeight());
            if (edge > MAX_PREVIEW_EDGE) {
                thumbnail = Bitmap.createScaledBitmap(source,
                        Math.max(1, source.getWidth() * MAX_PREVIEW_EDGE / edge),
                        Math.max(1, source.getHeight() * MAX_PREVIEW_EDGE / edge), true);
            }
            ByteArrayOutputStream image = new ByteArrayOutputStream();
            for (int quality = 75; quality >= 25; quality -= 10) {
                image.reset();
                if (!thumbnail.compress(Bitmap.CompressFormat.JPEG, quality, image)) {
                    throw new IOException("Unable to encode NFT image");
                }
                if (image.size() <= MAX_INLINE_IMAGE_BYTES) {
                    return image.toByteArray();
                }
            }
            throw new IOException("NFT thumbnail is too large");
        } finally {
            if (thumbnail != source) {
                thumbnail.recycle();
            }
            source.recycle();
        }
    }

    private void handleCameraClick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.CAMERA}, PERMISSION_CAMERA);
                return;
            }
        }
        startCamera();
    }

    private void handleGalleryClick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES}, PERMISSION_STORAGE);
                return;
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, PERMISSION_STORAGE);
                return;
            }
        }
        startGallery();
    }

    private void startCamera() {
        try {
            File photoFile = createImageFile();
            cameraOutputUri = FileProvider.getUriForFile(this, "com.example.brokerfi.fileprovider", photoFile);
            Intent cameraIntent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            cameraIntent.putExtra(MediaStore.EXTRA_OUTPUT, cameraOutputUri);
            cameraLauncher.launch(cameraIntent);
        } catch (IOException e) {
            Toast.makeText(this, R.string.mint_toast_create_file_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void startGallery() {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            galleryLauncher.launch(intent);
        } catch (Exception e) {
            Intent fallback = new Intent(Intent.ACTION_VIEW);
            fallback.setData(Uri.parse(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).toString()));
            startActivity(fallback);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_STORAGE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startGallery();
            } else {
                Toast.makeText(this, R.string.mint_toast_album_permission, Toast.LENGTH_SHORT).show();
            }
        }

        if (requestCode == PERMISSION_CAMERA) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startCamera();
            } else {
                Toast.makeText(this, R.string.mint_toast_camera_permission, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showSelectedImage(Uri uri) {
        if (uri == null) {
            Toast.makeText(this, R.string.mint_toast_load_image_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            uploadView.setImageBitmap(loadImage(uri));
            imageUri = uri;
        } catch (IOException | SecurityException e) {
            Toast.makeText(this, R.string.mint_toast_load_image_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private File createImageFile() throws IOException {
        String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        String fileName = "JPEG_" + timeStamp + "_";
        File storageDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        return File.createTempFile(fileName, ".jpg", storageDir);
    }

    private void prepareMint(String name, BigInteger shares, String gas, Uri selectedImage) {
        if (!NftMarketplaceClient.isConfigured()) {
            Toast.makeText(this, R.string.nft_market_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        BigInteger gasLimit;
        try {
            gasLimit = gas.isEmpty() ? null : new BigInteger(gas);
            if (gasLimit != null && (gasLimit.signum() <= 0 || gasLimit.bitLength() > 256)) {
                throw new NumberFormatException("Invalid gas limit");
            }
        } catch (NumberFormatException e) {
            edt_gas.setError(getString(R.string.buy_nfts_error_1));
            return;
        }

        btn_mint.setEnabled(false);
        new Thread(() -> {
            try {
                byte[] image = encodeImage(selectedImage);
                String uri = NftMetadata.prepareUri(name, image);
                String data = NftAbi.mint(uri, shares);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    btn_mint.setEnabled(true);
                    NftTransaction.send(this, NftMarketplaceClient.Target.COLLECTION, data, BigInteger.ZERO,
                            gasLimit, R.string.mint_nft, getString(R.string.nft_mint_review, name, shares.toString()),
                            R.string.mint_toast_mint_successful, R.string.mint_toast_mint_failed,
                            () -> startActivity(new Intent(this, CongratulationsMintActivity.class)), btn_mint);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    btn_mint.setEnabled(true);
                    Toast.makeText(this, R.string.nft_mint_metadata_failed, Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }
}
