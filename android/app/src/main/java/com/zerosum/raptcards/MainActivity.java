package com.zerosum.raptcards;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        // Local plugins must be registered before the bridge is created in super.onCreate().
        registerPlugin(RaptShellPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
