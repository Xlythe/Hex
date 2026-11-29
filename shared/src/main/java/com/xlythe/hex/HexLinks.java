package com.xlythe.hex;

import android.content.Intent;
import android.net.Uri;

public final class HexLinks {
    private HexLinks() {}

    public static boolean opensRules(Intent intent) {
        Uri uri = intent.getData();
        return Intent.ACTION_VIEW.equals(intent.getAction()) && uri != null
                && "https".equals(uri.getScheme()) && "hex.xlythe.com".equalsIgnoreCase(uri.getEncodedAuthority())
                && "/rules".equals(uri.getEncodedPath());
    }
}
