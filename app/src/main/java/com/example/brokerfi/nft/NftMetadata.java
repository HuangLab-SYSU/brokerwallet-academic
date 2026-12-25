package com.example.brokerfi.nft;

import android.util.Base64;

import com.example.brokerfi.BuildConfig;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class NftMetadata {
    private static final String DEMO_ORIGIN = "http://10.0.2.2:48548";
    private static final String JSON_PREFIX = "data:application/json;base64,";
    private static final String IMAGE_PREFIX = "data:image/jpeg;base64,";
    private static final int MAX_METADATA_BYTES = 64 * 1024;
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final OkHttpClient LOCAL_HTTP = new OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .callTimeout(2, TimeUnit.SECONDS)
            .build();

    final String name;
    final String imageUri;

    private NftMetadata(String name, String imageUri) {
        this.name = name;
        this.imageUri = imageUri;
    }

    static boolean useDemoStorage() {
        return BuildConfig.DEBUG && !BuildConfig.LOCAL_NFT_CONTRACT.isEmpty();
    }

    static String prepareUri(String name, byte[] image) throws IOException, JSONException {
        String base64 = Base64.encodeToString(image, Base64.NO_WRAP);
        JSONObject json = new JSONObject().put("name", name);
        if (!useDemoStorage()) {
            json.put("image", IMAGE_PREFIX + base64);
            return JSON_PREFIX + Base64.encodeToString(json.toString().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        }

        json.put("image", base64);
        Request request = new Request.Builder().url(DEMO_ORIGIN + "/metadata")
                .post(RequestBody.create(json.toString(), JSON)).build();
        String uri = new JSONObject(requestJson(request)).getString("uri");
        if (!isDemoUri(uri, ".json")) {
            throw new IOException("Unexpected metadata URI returned by demo service");
        }
        return uri;
    }

    static NftMetadata fromUri(String uri, String fallbackName) {
        try {
            JSONObject json;
            if (uri.startsWith(JSON_PREFIX) && uri.length() <= MAX_METADATA_BYTES) {
                byte[] bytes = Base64.decode(uri.substring(JSON_PREFIX.length()), Base64.NO_WRAP);
                json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            } else if (isDemoUri(uri, ".json")) {
                Request request = new Request.Builder().url(uri).build();
                json = new JSONObject(requestJson(request));
            } else {
                return new NftMetadata(fallbackName, "");
            }

            String name = json.optString("name", "").trim();
            String image = json.optString("image", "");
            return new NftMetadata(name.isEmpty() ? fallbackName : name, canDisplayImage(image) ? image : "");
        } catch (IOException | JSONException | IllegalArgumentException ignored) {
            return new NftMetadata(fallbackName, "");
        }
    }

    public static boolean canDisplayImage(String uri) {
        return uri.startsWith("data:image/") || isDemoUri(uri, ".jpg");
    }

    private static boolean isDemoUri(String uri, String extension) {
        String prefix = DEMO_ORIGIN + "/nft/";
        if (!useDemoStorage() || !uri.startsWith(prefix) || !uri.endsWith(extension)) {
            return false;
        }
        String id = uri.substring(prefix.length(), uri.length() - extension.length());
        return id.matches("[a-f0-9]{64}");
    }

    private static String requestJson(Request request) throws IOException {
        try (Response response = LOCAL_HTTP.newCall(request).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null) {
                throw new IOException("Metadata service returned HTTP " + response.code());
            }
            if (body.source().request(MAX_METADATA_BYTES + 1L)) {
                throw new IOException("Metadata response exceeds the size limit");
            }
            return body.source().readUtf8();
        }
    }
}
