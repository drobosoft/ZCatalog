package com.drobosoft.ZCatalog;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class Vault {
    private static final String ALIAS="catalog-session-aes-v1";
    private final SharedPreferences prefs;
    Vault(Context c) { prefs=c.getSharedPreferences("session_v1",Context.MODE_PRIVATE); }
    private KeyStore store() throws Exception { KeyStore k=KeyStore.getInstance("AndroidKeyStore"); k.load(null); return k; }
    private SecretKey key(boolean create) throws Exception {
        KeyStore k=store(); SecretKey old=(SecretKey)k.getKey(ALIAS,null);
        if(old!=null) return old;
        if(!create) throw new IOException("Klíč k uložené relaci není dostupný.");
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build());
        return g.generateKey();
    }
    void save(String host,Api.Session s) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,key(true));
        c.updateAAD(host.getBytes(StandardCharsets.UTF_8));
        byte[] ciphertext=c.doFinal(new JSONObject().put("id",s.id).put("key",s.key).toString().getBytes(StandardCharsets.UTF_8));
        if(!prefs.edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP))
            .putString("blob",Base64.encodeToString(ciphertext,Base64.NO_WRAP)).commit()) throw new IOException("Relaci nelze uložit.");
    }
    Api.Session load(String host) throws Exception {
        String blob=prefs.getString("blob",null); if(blob==null) return null;
        byte[] iv=Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,iv));
        c.updateAAD(host.getBytes(StandardCharsets.UTF_8));
        JSONObject d=new JSONObject(new String(c.doFinal(Base64.decode(blob,Base64.NO_WRAP)),StandardCharsets.UTF_8));
        return new Api.Session(d.getString("id"),d.getString("key"));
    }
    void clear() throws Exception {
        KeyStore k=store(); if(k.containsAlias(ALIAS)) k.deleteEntry(ALIAS);
        if(!prefs.edit().clear().commit()) throw new IOException("Nelze vymazat uloženou relaci.");
    }
}
