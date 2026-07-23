package com.bbh.expo.faceai.ui.widget;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.bbh.expo.faceai.R;
import com.bbh.expo.faceai.service.FaceSyncService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FaceSyncProgressDialog {
    private final Activity activity;
    private AlertDialog dialog;
    private TextView statusView;
    private TextView countView;
    private TextView percentView;
    private TextView progressCountView;
    private TextView failureTitleView;
    private TextView failureDetailsView;
    private ScrollView failureScrollView;
    private ProgressBar progressBar;
    private Button closeButton;

    public FaceSyncProgressDialog(Activity activity) {
        this.activity = activity;
    }

    public void showPreparing() {
        update(0, 0, 0, 0,
                activity.getString(R.string.sync_preparing),
                Collections.emptyList(), false);
    }

    public void update(Intent intent) {
        update(
                intent.getIntExtra(FaceSyncService.EXTRA_TOTAL, 0),
                intent.getIntExtra(FaceSyncService.EXTRA_CURRENT, 0),
                intent.getIntExtra(FaceSyncService.EXTRA_SUCCESS, 0),
                intent.getIntExtra(FaceSyncService.EXTRA_FAILED, 0),
                intent.getStringExtra(FaceSyncService.EXTRA_MESSAGE),
                getFailureDetails(intent),
                false);
    }

    public void complete(Intent intent) {
        int total = intent.getIntExtra(FaceSyncService.EXTRA_TOTAL, 0);
        int success = intent.getIntExtra(FaceSyncService.EXTRA_SUCCESS, 0);
        int failed = intent.getIntExtra(FaceSyncService.EXTRA_FAILED, 0);
        if (failed <= 0) {
            dismiss();
            return;
        }
        update(
                total,
                total,
                success,
                failed,
                activity.getString(R.string.sync_complete),
                getFailureDetails(intent),
                true);
    }

    public void dismiss() {
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    private void update(int total, int current, int success, int failed,
                        @Nullable String message, List<String> failureDetails,
                        boolean completed) {
        ensureDialog();

        statusView.setText(TextUtils.isEmpty(message)
                ? activity.getString(R.string.sync_in_progress)
                : message);
        countView.setText(activity.getString(
                R.string.sync_count_summary, success, failed));

        boolean indeterminate = !completed && total <= 0;
        progressBar.setIndeterminate(indeterminate);
        progressBar.setMax(Math.max(total, 1));
        progressBar.setProgress(completed
                ? Math.max(total, 1)
                : Math.min(current, Math.max(total, 1)));

        if (total > 0) {
            int percent = Math.min(100, Math.max(0, current * 100 / total));
            percentView.setText(activity.getString(R.string.sync_progress_percent, percent));
        } else {
            percentView.setText(R.string.sync_progress_unknown);
        }
        progressCountView.setText(activity.getString(
                R.string.sync_progress_count, current, total));

        boolean hasFailures = failureDetails != null && !failureDetails.isEmpty();
        failureTitleView.setVisibility(hasFailures ? View.VISIBLE : View.GONE);
        failureScrollView.setVisibility(hasFailures ? View.VISIBLE : View.GONE);
        failureDetailsView.setText(hasFailures
                ? TextUtils.join("\n", failureDetails)
                : "");
        if (hasFailures) {
            failureScrollView.post(() -> failureScrollView.fullScroll(View.FOCUS_DOWN));
        }

        closeButton.setVisibility(completed ? View.VISIBLE : View.GONE);
        show();
    }

    private void ensureDialog() {
        if (dialog != null) {
            return;
        }
        View content = activity.getLayoutInflater()
                .inflate(R.layout.dialog_face_sync_progress, null, false);
        statusView = content.findViewById(R.id.sync_status_message);
        countView = content.findViewById(R.id.sync_count);
        percentView = content.findViewById(R.id.sync_percent);
        progressCountView = content.findViewById(R.id.sync_progress_count);
        failureTitleView = content.findViewById(R.id.sync_failure_title);
        failureDetailsView = content.findViewById(R.id.sync_failure_details);
        failureScrollView = content.findViewById(R.id.sync_failure_scroll);
        progressBar = content.findViewById(R.id.sync_progress_bar);
        closeButton = content.findViewById(R.id.sync_close);
        closeButton.setOnClickListener(v -> dismiss());

        dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.sync_dialog_title)
                .setView(content)
                .setCancelable(false)
                .create();
        dialog.setCanceledOnTouchOutside(false);
    }

    private void show() {
        if (!activity.isFinishing()
                && !activity.isDestroyed()
                && dialog != null
                && !dialog.isShowing()) {
            dialog.show();
        }
    }

    private List<String> getFailureDetails(Intent intent) {
        ArrayList<String> details =
                intent.getStringArrayListExtra(FaceSyncService.EXTRA_FAILURE_DETAILS);
        return details == null ? Collections.emptyList() : details;
    }
}
