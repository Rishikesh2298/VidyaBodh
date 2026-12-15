package in.vidyabodh.app;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class ConnectionStore {
    private static final String ALIAS = "vidyabodh-connection";
    private static final String RECORD = "secureConnection";
    private final SharedPreferences preferences;

    ConnectionStore(SharedPreferences preferences) {
        this.preferences = preferences;
    }

    StudyService.Access restore(String proxy) {
        String record = preferences.getString(RECORD, "");
        if (record.isEmpty()) return null;
        try {
            String[] values = record.split("\\.", 2);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secret(false), new GCMParameterSpec(128,
                    Base64.decode(values[0], Base64.NO_WRAP)));
            byte[] plain = cipher.doFinal(Base64.decode(values[1], Base64.NO_WRAP));
            JSONObject stored = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            if(proxy.isEmpty() || stored.optString("token").isEmpty() || !proxy.equals(stored.optString("host",proxy))) {
                clear();
                return null;
            }
            return new StudyService.Access(proxy, stored.optString("token"));
        } catch (Exception error) {
            clear();
            return null;
        }
    }

    void remember(StudyService.Access access) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secret(true));
        byte[] plain = new JSONObject().put("host", access.proxy)
                .put("token", access.token).toString().getBytes(StandardCharsets.UTF_8);
        String record = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + "."
                + Base64.encodeToString(cipher.doFinal(plain), Base64.NO_WRAP);
        preferences.edit().putString(RECORD, record).apply();
    }

    void clear() {
        preferences.edit().remove(RECORD).apply();
    }

    private SecretKey secret(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null || !create) return existing;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }
}
