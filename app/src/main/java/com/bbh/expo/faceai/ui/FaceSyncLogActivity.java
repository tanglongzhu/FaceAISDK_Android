package com.bbh.expo.faceai.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bbh.expo.faceai.R;
import com.bbh.expo.faceai.db.FaceSyncDatabase;
import com.bbh.expo.faceai.model.FaceSyncRecord;
import com.bbh.expo.faceai.service.FaceSyncService;
import com.faceAI.demo.base.AbsBaseActivity;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FaceSyncLogActivity extends AbsBaseActivity {
    private TextView summaryView;
    private TextView failureDetailsView;
    private FaceSyncStateAdapter adapter;
    private LocalBroadcastManager broadcastManager;
    private final ExecutorService databaseExecutor = Executors.newSingleThreadExecutor();
    private final BroadcastReceiver syncStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadSyncStates();
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_face_sync_log);
        setSupportActionBar(findViewById(R.id.toolbar));
        Objects.requireNonNull(getSupportActionBar()).setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setTitle(R.string.sync_info);

        summaryView = findViewById(R.id.sync_log_summary);
        failureDetailsView = findViewById(R.id.sync_log_failure_details);
        RecyclerView tableView = findViewById(R.id.sync_state_table);
        tableView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new FaceSyncStateAdapter();
        tableView.setAdapter(adapter);

        broadcastManager = LocalBroadcastManager.getInstance(this);
        broadcastManager.registerReceiver(syncStateReceiver,
                new IntentFilter(FaceSyncService.ACTION_SYNC_STATE_UPDATED));
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadSyncStates();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void loadSyncStates() {
        databaseExecutor.execute(() -> {
            List<FaceSyncRecord> records =
                    FaceSyncDatabase.getInstance(this).getFaceSyncStates();
            runOnUiThread(() -> displaySyncStates(records));
        });
    }

    private void displaySyncStates(List<FaceSyncRecord> records) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        int success = 0;
        int failed = 0;
        List<String> failureDetails = new ArrayList<>();
        for (FaceSyncRecord record : records) {
            if (record.syncStatus == FaceSyncRecord.SYNCED) {
                success++;
            } else if (record.syncStatus == FaceSyncRecord.SYNC_FAILED) {
                failed++;
                failureDetails.add(getString(
                        R.string.sync_failure_detail,
                        displayValue(record.faceID),
                        displayValue(record.faceName),
                        displayValue(record.lastError)));
            }
        }

        summaryView.setText(getString(R.string.sync_log_summary, success, failed));
        if (failureDetails.isEmpty()) {
            failureDetailsView.setText(R.string.sync_no_failures);
            failureDetailsView.setTextColor(Color.GRAY);
        } else {
            failureDetailsView.setText(TextUtils.join("\n", failureDetails));
            failureDetailsView.setTextColor(Color.rgb(211, 47, 47));
        }
        adapter.submitList(records);
    }

    private String displayValue(String value) {
        return TextUtils.isEmpty(value)
                ? "-"
                : value.replace('\n', ' ').replace('\r', ' ');
    }

    @Override
    protected void onDestroy() {
        if (broadcastManager != null) {
            broadcastManager.unregisterReceiver(syncStateReceiver);
        }
        databaseExecutor.shutdownNow();
        super.onDestroy();
    }

    private static final class FaceSyncStateAdapter
            extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_HEADER = 0;
        private static final int TYPE_DATA = 1;
        private static final int TYPE_EMPTY = 2;
        private static final String[] COLUMN_NAMES = {
                "face_id",
                "face_name",
                "face_img_url",
                "local_image_path",
                "sync_status",
                "verified_status",
                "feature_update_time",
                "verified_time",
                "last_error",
                "updated_at",
                "sync_failure_count"
        };

        private final List<FaceSyncRecord> records = new ArrayList<>();
        private final DateFormat timeFormat =
                new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

        void submitList(List<FaceSyncRecord> newRecords) {
            records.clear();
            records.addAll(newRecords);
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            if (position == 0) {
                return TYPE_HEADER;
            }
            return records.isEmpty() ? TYPE_EMPTY : TYPE_DATA;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(
                @NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            if (viewType == TYPE_EMPTY) {
                return new EmptyViewHolder(inflater.inflate(
                        R.layout.item_face_sync_state_empty, parent, false));
            }
            return new RowViewHolder(inflater.inflate(
                    R.layout.item_face_sync_state_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof EmptyViewHolder) {
                ((EmptyViewHolder) holder).message.setText(R.string.sync_log_empty);
                return;
            }

            RowViewHolder rowHolder = (RowViewHolder) holder;
            if (position == 0) {
                rowHolder.bind(COLUMN_NAMES, true);
                return;
            }

            FaceSyncRecord record = records.get(position - 1);
            rowHolder.bind(new String[]{
                    value(record.faceID),
                    value(record.faceName),
                    value(record.faceImgUrl),
                    value(record.localImagePath),
                    String.valueOf(record.syncStatus),
                    String.valueOf(record.verifiedStatus),
                    formatTime(record.featureUpdateTime),
                    formatTime(record.verifiedTime),
                    value(record.lastError),
                    formatTime(record.updatedAt),
                    String.valueOf(record.syncFailureCount)
            }, false);
        }

        @Override
        public int getItemCount() {
            return records.isEmpty() ? 2 : records.size() + 1;
        }

        private String value(String value) {
            return TextUtils.isEmpty(value) ? "-" : value;
        }

        private String formatTime(long timestamp) {
            return timestamp <= 0 ? "-" : timeFormat.format(new Date(timestamp));
        }

        private static final class RowViewHolder extends RecyclerView.ViewHolder {
            private final TextView[] cells;

            RowViewHolder(@NonNull View itemView) {
                super(itemView);
                cells = new TextView[]{
                        itemView.findViewById(R.id.column_face_id),
                        itemView.findViewById(R.id.column_face_name),
                        itemView.findViewById(R.id.column_face_img_url),
                        itemView.findViewById(R.id.column_local_image_path),
                        itemView.findViewById(R.id.column_sync_status),
                        itemView.findViewById(R.id.column_verified_status),
                        itemView.findViewById(R.id.column_feature_update_time),
                        itemView.findViewById(R.id.column_verified_time),
                        itemView.findViewById(R.id.column_last_error),
                        itemView.findViewById(R.id.column_updated_at),
                        itemView.findViewById(R.id.column_sync_failure_count)
                };
            }

            void bind(String[] values, boolean header) {
                itemView.setBackgroundColor(header ? 0xFFECEFF1 : Color.WHITE);
                for (int i = 0; i < cells.length; i++) {
                    cells[i].setText(values[i]);
                    cells[i].setTypeface(null,
                            header ? Typeface.BOLD : Typeface.NORMAL);
                    cells[i].setTextColor(header ? 0xFF263238 : 0xFF212121);
                    cells[i].setTextIsSelectable(!header);
                }
            }
        }

        private static final class EmptyViewHolder extends RecyclerView.ViewHolder {
            final TextView message;

            EmptyViewHolder(@NonNull View itemView) {
                super(itemView);
                message = (TextView) itemView;
            }
        }
    }
}
