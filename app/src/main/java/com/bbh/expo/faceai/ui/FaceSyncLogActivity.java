package com.bbh.expo.faceai.ui;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bbh.expo.faceai.R;
import com.bbh.expo.faceai.db.FaceSyncDatabase;
import com.bbh.expo.faceai.model.FaceSyncRecord;
import com.bbh.expo.faceai.service.FaceSyncService;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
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
    private EditText userIDSearchInput;
    private RecyclerView tableView;
    private HorizontalScrollView tableHorizontalScroll;
    private FaceSyncStateAdapter adapter;
    private Runnable clearHighlightRunnable;
    private AlertDialog imagePreviewDialog;
    private AlertDialog faceNameSearchDialog;
    private EditText faceNameSearchInput;
    private TextView faceNameSearchCountView;
    private FaceNameSearchAdapter faceNameSearchAdapter;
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
        userIDSearchInput = findViewById(R.id.sync_user_id_search_input);
        tableView = findViewById(R.id.sync_state_table);
        tableHorizontalScroll = findViewById(R.id.sync_state_horizontal_scroll);
        tableView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new FaceSyncStateAdapter(this::showImagePreview);
        tableView.setAdapter(adapter);
        FaceSyncStateAdapter.bindHeader(
                findViewById(R.id.sync_state_table_header));
        findViewById(R.id.sync_user_id_search_button)
                .setOnClickListener(v -> locateUserID());
        findViewById(R.id.sync_face_name_search_button)
                .setOnClickListener(v -> showFaceNameSearchDialog());
        userIDSearchInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                locateUserID();
                return true;
            }
            return false;
        });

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

    private void locateUserID() {
        String userID = userIDSearchInput.getText().toString().trim();
        if (TextUtils.isEmpty(userID)) {
            userIDSearchInput.setError(getString(R.string.sync_search_empty));
            return;
        }

        int position = adapter.findPositionByFaceID(userID);
        if (position < 0) {
            Toast.makeText(this,
                    getString(R.string.sync_search_not_found, userID),
                    Toast.LENGTH_SHORT).show();
            return;
        }

        tableHorizontalScroll.smoothScrollTo(0, 0);
        RecyclerView.LayoutManager layoutManager = tableView.getLayoutManager();
        if (layoutManager instanceof LinearLayoutManager) {
            ((LinearLayoutManager) layoutManager)
                    .scrollToPositionWithOffset(position, 0);
        } else {
            tableView.scrollToPosition(position);
        }
        adapter.highlightFaceID(userID);
        if (clearHighlightRunnable != null) {
            tableView.removeCallbacks(clearHighlightRunnable);
        }
        clearHighlightRunnable = () -> adapter.clearHighlight(userID);
        tableView.postDelayed(clearHighlightRunnable, 3000L);

        InputMethodManager inputMethodManager =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        inputMethodManager.hideSoftInputFromWindow(
                userIDSearchInput.getWindowToken(), 0);
        userIDSearchInput.clearFocus();
    }

    private void showFaceNameSearchDialog() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (faceNameSearchDialog != null && faceNameSearchDialog.isShowing()) {
            faceNameSearchInput.requestFocus();
            return;
        }

        View searchView = getLayoutInflater()
                .inflate(R.layout.dialog_face_name_search, null, false);
        faceNameSearchInput =
                searchView.findViewById(R.id.sync_face_name_search_input);
        faceNameSearchCountView =
                searchView.findViewById(R.id.sync_face_name_search_count);
        RecyclerView resultsView =
                searchView.findViewById(R.id.sync_face_name_search_results);
        resultsView.setLayoutManager(new LinearLayoutManager(this));
        faceNameSearchAdapter = new FaceNameSearchAdapter(this::showImagePreview);
        resultsView.setAdapter(faceNameSearchAdapter);
        FaceNameSearchAdapter.bindHeader(
                searchView.findViewById(R.id.sync_face_name_search_header));

        faceNameSearchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence text, int start, int before, int count) {
                updateFaceNameSearchResults();
            }

            @Override
            public void afterTextChanged(Editable editable) {
            }
        });

        faceNameSearchDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.sync_search_face_name_title)
                .setView(searchView)
                .setPositiveButton(R.string.sync_close, null)
                .create();
        faceNameSearchDialog.setOnDismissListener(dialog -> {
            faceNameSearchDialog = null;
            faceNameSearchInput = null;
            faceNameSearchCountView = null;
            faceNameSearchAdapter = null;
        });
        faceNameSearchDialog.show();
        if (faceNameSearchDialog.getWindow() != null) {
            faceNameSearchDialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        updateFaceNameSearchResults();
        faceNameSearchInput.requestFocus();
    }

    private void updateFaceNameSearchResults() {
        if (faceNameSearchAdapter == null
                || faceNameSearchInput == null
                || faceNameSearchCountView == null) {
            return;
        }
        String query = faceNameSearchInput.getText().toString().trim();
        List<FaceSyncRecord> matches = adapter.findByFaceName(query);
        faceNameSearchAdapter.submitList(matches);
        faceNameSearchCountView.setText(
                getString(R.string.sync_search_face_name_count, matches.size()));
    }

    private void showImagePreview(String imageUrl) {
        if (TextUtils.isEmpty(imageUrl) || isFinishing() || isDestroyed()) {
            return;
        }
        if (imagePreviewDialog != null && imagePreviewDialog.isShowing()) {
            imagePreviewDialog.dismiss();
        }

        View previewView = getLayoutInflater()
                .inflate(R.layout.dialog_face_image_preview, null, false);
        ImageView imageView = previewView.findViewById(R.id.face_image_preview);
        Glide.with(this)
                .load(imageUrl)
                .placeholder(android.R.drawable.ic_menu_gallery)
                .error(android.R.drawable.ic_dialog_alert)
                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                .into(imageView);

        imagePreviewDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.sync_image_preview)
                .setView(previewView)
                .setPositiveButton(R.string.sync_close, null)
                .create();
        imagePreviewDialog.setOnDismissListener(dialog -> {
            Glide.with(getApplicationContext()).clear(imageView);
            imagePreviewDialog = null;
        });
        imagePreviewDialog.show();
        if (imagePreviewDialog.getWindow() != null) {
            imagePreviewDialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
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
        updateFaceNameSearchResults();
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
        if (clearHighlightRunnable != null) {
            tableView.removeCallbacks(clearHighlightRunnable);
        }
        if (imagePreviewDialog != null && imagePreviewDialog.isShowing()) {
            imagePreviewDialog.dismiss();
        }
        if (faceNameSearchDialog != null && faceNameSearchDialog.isShowing()) {
            faceNameSearchDialog.dismiss();
        }
        databaseExecutor.shutdownNow();
        super.onDestroy();
    }

    private static final class FaceSyncStateAdapter
            extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_DATA = 0;
        private static final int TYPE_EMPTY = 1;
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
        private final ImageUrlClickListener imageUrlClickListener;
        private String highlightedFaceID;

        FaceSyncStateAdapter(ImageUrlClickListener imageUrlClickListener) {
            this.imageUrlClickListener = imageUrlClickListener;
        }

        void submitList(List<FaceSyncRecord> newRecords) {
            records.clear();
            records.addAll(newRecords);
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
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
            FaceSyncRecord record = records.get(position);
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
            }, false, TextUtils.equals(record.faceID, highlightedFaceID));
            rowHolder.bindImageUrl(record.faceImgUrl, imageUrlClickListener);
        }

        @Override
        public int getItemCount() {
            return records.isEmpty() ? 1 : records.size();
        }

        static void bindHeader(View headerView) {
            new RowViewHolder(headerView).bind(COLUMN_NAMES, true, false);
        }

        int findPositionByFaceID(String faceID) {
            for (int i = 0; i < records.size(); i++) {
                if (TextUtils.equals(records.get(i).faceID, faceID)) {
                    return i;
                }
            }
            return -1;
        }

        List<FaceSyncRecord> findByFaceName(String query) {
            List<FaceSyncRecord> matches = new ArrayList<>();
            String normalizedQuery = query.toLowerCase(Locale.ROOT);
            for (FaceSyncRecord record : records) {
                if (TextUtils.isEmpty(normalizedQuery)
                        || (!TextUtils.isEmpty(record.faceName)
                        && record.faceName.toLowerCase(Locale.ROOT)
                        .contains(normalizedQuery))) {
                    matches.add(record);
                }
            }
            return matches;
        }

        void highlightFaceID(String faceID) {
            String previousFaceID = highlightedFaceID;
            highlightedFaceID = faceID;
            int previousPosition = findPositionByFaceID(previousFaceID);
            int currentPosition = findPositionByFaceID(faceID);
            if (previousPosition >= 0 && previousPosition != currentPosition) {
                notifyItemChanged(previousPosition);
            }
            if (currentPosition >= 0) {
                notifyItemChanged(currentPosition);
            }
        }

        void clearHighlight(String faceID) {
            if (!TextUtils.equals(highlightedFaceID, faceID)) {
                return;
            }
            highlightedFaceID = null;
            int position = findPositionByFaceID(faceID);
            if (position >= 0) {
                notifyItemChanged(position);
            }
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

            void bind(String[] values, boolean header, boolean highlighted) {
                itemView.setBackgroundColor(header
                        ? 0xFFECEFF1
                        : highlighted ? 0xFFFFF3CD : Color.WHITE);
                for (int i = 0; i < cells.length; i++) {
                    cells[i].setText(values[i]);
                    cells[i].setTypeface(null,
                            header ? Typeface.BOLD : Typeface.NORMAL);
                    cells[i].setTextColor(header ? 0xFF263238 : 0xFF212121);
                    cells[i].setTextIsSelectable(!header);
                }
            }

            void bindImageUrl(
                    String imageUrl, ImageUrlClickListener imageUrlClickListener) {
                TextView imageUrlView = cells[2];
                boolean clickable = !TextUtils.isEmpty(imageUrl)
                        && imageUrlClickListener != null;
                imageUrlView.setTextColor(clickable ? 0xFF1565C0 : 0xFF212121);
                int paintFlags = imageUrlView.getPaintFlags();
                imageUrlView.setPaintFlags(clickable
                        ? paintFlags | Paint.UNDERLINE_TEXT_FLAG
                        : paintFlags & ~Paint.UNDERLINE_TEXT_FLAG);
                imageUrlView.setTextIsSelectable(false);
                imageUrlView.setOnClickListener(clickable
                        ? view -> imageUrlClickListener.onImageUrlClick(imageUrl)
                        : null);
                imageUrlView.setClickable(clickable);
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

    private static final class FaceNameSearchAdapter
            extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_DATA = 0;
        private static final int TYPE_EMPTY = 1;
        private static final String[] COLUMN_NAMES = {
                "face_id",
                "face_name",
                "face_img_url"
        };

        private final List<FaceSyncRecord> records = new ArrayList<>();
        private final ImageUrlClickListener imageUrlClickListener;

        FaceNameSearchAdapter(ImageUrlClickListener imageUrlClickListener) {
            this.imageUrlClickListener = imageUrlClickListener;
        }

        void submitList(List<FaceSyncRecord> newRecords) {
            records.clear();
            records.addAll(newRecords);
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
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
            return new SearchRowViewHolder(inflater.inflate(
                    R.layout.item_face_name_search_row, parent, false));
        }

        @Override
        public void onBindViewHolder(
                @NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof EmptyViewHolder) {
                ((EmptyViewHolder) holder).message.setText(
                        R.string.sync_search_face_name_empty);
                return;
            }
            FaceSyncRecord record = records.get(position);
            ((SearchRowViewHolder) holder).bind(
                    value(record.faceID),
                    value(record.faceName),
                    value(record.faceImgUrl),
                    false,
                    imageUrlClickListener);
        }

        @Override
        public int getItemCount() {
            return records.isEmpty() ? 1 : records.size();
        }

        static void bindHeader(View headerView) {
            new SearchRowViewHolder(headerView).bind(
                    COLUMN_NAMES[0],
                    COLUMN_NAMES[1],
                    COLUMN_NAMES[2],
                    true,
                    null);
        }

        private static String value(String value) {
            return TextUtils.isEmpty(value) ? "-" : value;
        }

        private static final class SearchRowViewHolder
                extends RecyclerView.ViewHolder {
            private final TextView faceIDView;
            private final TextView faceNameView;
            private final TextView imageUrlView;

            SearchRowViewHolder(@NonNull View itemView) {
                super(itemView);
                faceIDView = itemView.findViewById(R.id.column_face_id);
                faceNameView = itemView.findViewById(R.id.column_face_name);
                imageUrlView = itemView.findViewById(R.id.column_face_img_url);
            }

            void bind(
                    String faceID,
                    String faceName,
                    String imageUrl,
                    boolean header,
                    ImageUrlClickListener imageUrlClickListener) {
                itemView.setBackgroundColor(header ? 0xFFECEFF1 : Color.WHITE);
                TextView[] cells = {faceIDView, faceNameView, imageUrlView};
                String[] values = {faceID, faceName, imageUrl};
                for (int i = 0; i < cells.length; i++) {
                    cells[i].setText(values[i]);
                    cells[i].setTypeface(
                            null, header ? Typeface.BOLD : Typeface.NORMAL);
                    cells[i].setTextColor(
                            header ? 0xFF263238 : 0xFF212121);
                    cells[i].setTextIsSelectable(!header);
                }

                boolean imageClickable = !header
                        && !TextUtils.isEmpty(imageUrl)
                        && !TextUtils.equals(imageUrl, "-")
                        && imageUrlClickListener != null;
                imageUrlView.setTextColor(
                        imageClickable ? 0xFF1565C0
                                : header ? 0xFF263238 : 0xFF212121);
                int paintFlags = imageUrlView.getPaintFlags();
                imageUrlView.setPaintFlags(imageClickable
                        ? paintFlags | Paint.UNDERLINE_TEXT_FLAG
                        : paintFlags & ~Paint.UNDERLINE_TEXT_FLAG);
                imageUrlView.setTextIsSelectable(false);
                imageUrlView.setOnClickListener(imageClickable
                        ? view -> imageUrlClickListener.onImageUrlClick(imageUrl)
                        : null);
                imageUrlView.setClickable(imageClickable);
            }
        }

        private static final class EmptyViewHolder
                extends RecyclerView.ViewHolder {
            final TextView message;

            EmptyViewHolder(@NonNull View itemView) {
                super(itemView);
                message = (TextView) itemView;
            }
        }
    }

    private interface ImageUrlClickListener {
        void onImageUrlClick(String imageUrl);
    }
}
