package com.ahmad.micrographics;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

import java.util.function.Consumer;

/** Gets Android's answers about an update started by Updater, and shows its confirmation screen. */
public class UpdateReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings("deprecation") // the typed getParcelableExtra needs API 33
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_SUCCESS) return;
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        Consumer<String> listener = Updater.onInstallFailed;
        if (listener == null) return;
        String reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        listener.accept(status == PackageInstaller.STATUS_FAILURE_ABORTED
                ? context.getString(R.string.update_cancelled)
                : context.getString(R.string.update_failed, reason == null ? "code " + status : reason));
    }
}
