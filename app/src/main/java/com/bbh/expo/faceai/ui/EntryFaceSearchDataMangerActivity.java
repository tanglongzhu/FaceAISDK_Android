package com.bbh.expo.faceai.ui;

import static com.faceAI.demo.FaceAISettingsActivity.UVC_CAMERA_TYPE;
import static com.faceAI.demo.SysCamera.addFace.AddFaceFeatureActivity.ADD_FACE_IMAGE_TYPE_KEY;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ai.face.core.engine.FaceAISDKEngine;
import com.ai.face.core.utils.FaceAICameraType;
import com.ai.face.faceSearch.search.FaceSearchFeatureManger;
import com.ai.face.faceSearch.search.Image2FaceFeature;
import com.bbh.expo.faceai.db.FaceSyncDatabase;
import com.bbh.expo.faceai.model.FaceSyncRecord;
import com.bbh.expo.faceai.service.FaceSyncService;
import com.bbh.expo.faceai.WelcomeActivity;
import com.bbh.expo.faceai.utils.DataCleanupManager;
import com.bbh.expo.faceai.utils.ExhibitionTypeConfig;
import com.bbh.expo.faceai.utils.RecognitionVerifyManager;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.signature.ObjectKey;
import com.chad.library.adapter4.BaseQuickAdapter;
import com.chad.library.adapter4.viewholder.QuickViewHolder;
import com.faceAI.demo.FaceSDKConfig;
import com.bbh.expo.faceai.R;
import com.faceAI.demo.SysCamera.addFace.AddFaceFeatureActivity;
import com.faceAI.demo.SysCamera.verify.AbsAddFaceFromAlbumActivity;
import com.faceAI.demo.UVCCamera.addFace.AddFace_UVCCameraActivity;
import com.tencent.mmkv.MMKV;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * FaceAISDK 工作仅仅需要人脸特征值就可以工作不需图片，保存图片是为了可视化操作演示方便以及某些业务场景还要关联图片
 * <p>
 * <p>
 * 网盘分享的3000 张人脸图链接: https://pan.baidu.com/s/1RfzJlc-TMDb0lQMFKpA-tQ?pwd=Face 提取码: Face
 *
 * @author FaceAISDK.service@gmail.com
 */
public class EntryFaceSearchDataMangerActivity extends AbsAddFaceFromAlbumActivity {
    private final List<FaceSyncRecord> faceImageList = new ArrayList<>();
    private FaceImageListAdapter faceImageListAdapter;
    public static final int REQUEST_ADD_FACE_IMAGE = 10086;
    private LocalBroadcastManager broadcastManager;
    private ProgressDialog syncProgressDialog;
    private final BroadcastReceiver dataChangedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            if (FaceSyncService.ACTION_SYNC_PROGRESS.equals(intent.getAction())) {
                showSyncProgress(intent);
            } else if (FaceSyncService.ACTION_SYNC_COMPLETE.equals(intent.getAction())) {
                showSyncComplete(intent);
                updateFaceList();
            } else {
                updateFaceList();
            }
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_entry_face_data_manger);
        setSupportActionBar(findViewById(R.id.toolbar));
        Objects.requireNonNull(getSupportActionBar()).setDisplayHomeAsUpEnabled(true);
        int exhibitionType = ExhibitionTypeConfig.get(this);
        getSupportActionBar().setTitle(getString(
                R.string.face_manager_title_with_activity_type,
                getString(R.string.face_search_data_manger),
                ExhibitionTypeConfig.getDisplayName(this, exhibitionType)));

        int spanCount = 3;
        int ori = getResources().getConfiguration().orientation;
        //横屏每行显示5张图，竖屏每行3张
        if (ori == Configuration.ORIENTATION_LANDSCAPE) {
            spanCount = 5;
        }
        GridLayoutManager gridLayoutManager = new GridLayoutManager(this, spanCount);
        RecyclerView mRecyclerView = findViewById(R.id.recyclerView);
        mRecyclerView.setLayoutManager(gridLayoutManager);

        faceImageListAdapter = new FaceImageListAdapter(faceImageList);
        mRecyclerView.setAdapter(faceImageListAdapter);

        //删除本地的人脸照片和对应的特征值，删除后对应的人将无法被程序识别
        faceImageListAdapter.setOnItemLongClickListener((adapter, view, i) -> {
            FaceSyncRecord record = faceImageListAdapter.getItem(i);
            if (record == null) {
                return false;
            }
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.sure_delete_face_title) + record.faceID + "?")
                    .setMessage(R.string.sure_delete_face_tips)
                    .setPositiveButton(R.string.confirm, (dialog, which) -> {
                        deleteOneFace(record);
                        updateFaceList();
                    })
                    .setNegativeButton(R.string.cancel, null).show();
            return false;
        });

        faceImageListAdapter.setStateViewLayout(this, R.layout.empty_layout);
        faceImageListAdapter.setStateViewEnable(true);
        if (faceImageListAdapter.getStateView() != null) {
            //faceImageListAdapter.getStateView().setOnClickListener(v -> copyFaceTestImage());
        }

        TextView tips = findViewById(R.id.message);
        tips.setOnLongClickListener(v -> {
            new AlertDialog.Builder(EntryFaceSearchDataMangerActivity.this)
                    .setTitle("Delete All Face Images？")
                    .setMessage("Are you sure to delete all face images? dangerous operation!")
                    .setPositiveButton(R.string.confirm, (dialog, which) -> {
                        DataCleanupManager.clearAll(this);
                        updateFaceList();
                    })
                    .setNegativeButton(R.string.cancel, null).show();
            return false;
        });

        //添加人脸照片，UVC协议摄像头添加还是普通的系统相机
        if (getIntent().getExtras() != null && getIntent().getExtras().getBoolean("isAdd")) {
            MMKV mmkv = MMKV.defaultMMKV();
            int cameraType = mmkv.decodeInt(UVC_CAMERA_TYPE, FaceAICameraType.SYSTEM_CAMERA);

            Intent addFaceIntent;
            if (cameraType == FaceAICameraType.SYSTEM_CAMERA) {
                addFaceIntent = new Intent(getBaseContext(), AddFaceFeatureActivity.class);
                addFaceIntent.putExtra(ADD_FACE_IMAGE_TYPE_KEY, AddFaceFeatureActivity.AddFaceImageTypeEnum.FACE_SEARCH.name());
            } else {
                addFaceIntent = new Intent(getBaseContext(), AddFace_UVCCameraActivity.class);
                addFaceIntent.putExtra(ADD_FACE_IMAGE_TYPE_KEY, AddFace_UVCCameraActivity.AddFaceImageTypeEnum.FACE_SEARCH.name());
            }
            startActivityForResult(addFaceIntent, REQUEST_ADD_FACE_IMAGE);
        }

        broadcastManager = LocalBroadcastManager.getInstance(this);
        IntentFilter filter = new IntentFilter();
        filter.addAction(FaceSyncService.ACTION_SYNC_PROGRESS);
        filter.addAction(FaceSyncService.ACTION_SYNC_COMPLETE);
        filter.addAction(FaceSyncService.ACTION_FACE_LIBRARY_UPDATED);
        filter.addAction(RecognitionVerifyManager.ACTION_VERIFY_UPDATED);
        broadcastManager.registerReceiver(dataChangedReceiver, filter);
    }

    /**
     * 人脸搜索(1:N ，M：N )保存人脸 相册选择的照片,裁剪等处理好数据后返回了
     */
    @Override
    public void disposeSelectImage(@NotNull String faceID, @NotNull Bitmap disposedBitmap, @NonNull String faceFeature) {
        //保存到人脸搜索目录；如果你的业务不需要裁剪矫正好的人脸也可以不缓存
        FaceAISDKEngine.getInstance(this).saveCroppedFaceImage(disposedBitmap, FaceSDKConfig.CACHE_SEARCH_FACE_DIR, faceID);

        //tag 和 group 可以用来做标记和分组。人脸搜索的时候可以加快速度降低误差
        FaceSearchFeatureManger.getInstance(this)
                .insertFaceFeature(faceID, faceFeature, System.currentTimeMillis(), "tag", "group");
        FaceSyncDatabase.getInstance(this).markSynced(
                faceID,
                faceID,
                "",
                FaceSDKConfig.CACHE_SEARCH_FACE_DIR + faceID,
                System.currentTimeMillis());

        updateFaceList();
    }


    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
    }

    /**
     * 刷新人脸照片列表
     */
    @Override
    protected void onResume() {
        super.onResume();
        updateFaceList(); //太粗暴了，每次刷新，Demo演示就不优化了，根据自己业务处理
    }


    private void updateFaceList() {
        // 开启子线程处理数据
        new Thread(() -> {
            List<FaceSyncRecord> tempList = FaceSyncDatabase.getInstance(this).getAllFaces();

            // 切回主线程更新 UI
            runOnUiThread(() -> {
                faceImageList.clear();
                faceImageList.addAll(tempList);
                faceImageListAdapter.submitList(new ArrayList<>(faceImageList));
            });
        }).start();
    }

    /**
     * 右上角加三种方式添加人脸
     *
     * @param item
     * @return
     */
    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            finish();
        } else if (itemId == R.id.photo_sycn) {  //同步数据
            showSyncProgress(0, 0, 0, 0, "正在准备同步人脸数据");
            FaceSyncService.start(this, true);
        } else if (itemId == R.id.photo_delete) {//清除数据
            new AlertDialog.Builder(this)
                    .setTitle("清除全部数据？")
                    .setMessage("将清除本机人脸库、图片缓存和核销队列。")
                    .setPositiveButton(R.string.confirm, (dialog, which) -> {
                        DataCleanupManager.clearAll(this);
                        updateFaceList();
                        Toast.makeText(this, "已清除全部数据", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        } else if (itemId == R.id.activity_type) {
            showActivityTypeDialog();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.bbh_menu, menu);
        return super.onCreateOptionsMenu(menu);
    }

    private void showActivityTypeDialog() {
        int currentType = ExhibitionTypeConfig.get(this);
        int[] selectedType = {currentType};
        String[] typeNames = {
                ExhibitionTypeConfig.getDisplayName(
                        this, ExhibitionTypeConfig.TYPE_EXHIBITION),
                ExhibitionTypeConfig.getDisplayName(
                        this, ExhibitionTypeConfig.TYPE_HOUSE_TRADE)
        };
        int checkedItem = currentType == ExhibitionTypeConfig.TYPE_HOUSE_TRADE ? 1 : 0;

        new AlertDialog.Builder(this)
                .setTitle(R.string.activity_type)
                .setSingleChoiceItems(typeNames, checkedItem, (dialog, which) ->
                        selectedType[0] = which == 1
                                ? ExhibitionTypeConfig.TYPE_HOUSE_TRADE
                                : ExhibitionTypeConfig.TYPE_EXHIBITION)
                .setPositiveButton(R.string.confirm, (dialog, which) -> {
                    if (selectedType[0] != currentType) {
                        showActivityTypeChangeConfirmation(selectedType[0]);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showActivityTypeChangeConfirmation(int newType) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.activity_type_change_confirm_title)
                .setMessage(R.string.activity_type_change_warning)
                .setPositiveButton(R.string.confirm, (dialog, which) ->
                        applyActivityTypeChange(newType))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void applyActivityTypeChange(int newType) {
        if (!ExhibitionTypeConfig.save(this, newType)) {
            Toast.makeText(this, R.string.activity_type_save_failed, Toast.LENGTH_SHORT).show();
            return;
        }

        stopService(new Intent(this, FaceSyncService.class));
        DataCleanupManager.clearAll(this);

        Intent restartIntent = new Intent(this, WelcomeActivity.class);
        restartIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(restartIntent);
    }

    /**
     * 简单的图片列表适配器写法
     */
    public class FaceImageListAdapter extends BaseQuickAdapter<FaceSyncRecord, QuickViewHolder> {
        public FaceImageListAdapter(List<FaceSyncRecord> data) {
            super();
            submitList(data);
        }

        @NonNull
        @Override
        protected QuickViewHolder onCreateViewHolder(@NonNull Context context, @NonNull ViewGroup parent, int viewType) {
            return new QuickViewHolder(R.layout.item_entry_face_sync, parent);
        }

        @Override
        protected void onBindViewHolder(@NonNull QuickViewHolder helper, int position, @Nullable FaceSyncRecord record) {
            if (record == null) return;

            Glide.with(helper.<ImageView>getView(R.id.face_image)).load(record.localImagePath)
                    .override(333, 333) // 限制加载尺寸，极大降低内存峰值
                    .skipMemoryCache(false) //启用内存缓存
                    .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC) //人脸图有缓存会导致同名人脸图片更新还是上一次的缓存
                    // 【关键代码】文件被修改（时间戳变了），才会刷新
                    .signature(new ObjectKey(record.updatedAt)) //如果是网络图请取后台时间
                    .into(helper.<ImageView>getView(R.id.face_image));

            TextView faceName = helper.getView(R.id.face_name);
            String title = record.faceName == null || record.faceName.isEmpty()
                    ? record.faceID
                    : record.faceName + " / " + record.faceID;
            faceName.setText(title);

            TextView verifyStatus = helper.getView(R.id.verify_status);
            verifyStatus.setText(record.isVerified() ? "已核销" : "未核销");
            verifyStatus.setBackgroundColor(record.isVerified() ? 0xCC2E7D32 : 0xCC666666);

            TextView syncStatus = helper.getView(R.id.sync_status);
            syncStatus.setText(syncStatusText(record));
        }
    }

    private String syncStatusText(FaceSyncRecord record) {
        if (record.syncStatus == FaceSyncRecord.SYNCED) {
            return "已入库";
        }
        if (record.syncStatus == FaceSyncRecord.SYNC_FAILED) {
            return "入库失败：" + (record.lastError == null ? "" : record.lastError);
        }
        return "待入库";
    }

    private void deleteOneFace(FaceSyncRecord record) {
        FaceSearchFeatureManger.getInstance(this).deleteFaceFaceFeature(record.faceID);
        Image2FaceFeature.getInstance(getApplication())
                .deleteFaceImage(FaceSDKConfig.CACHE_SEARCH_FACE_DIR + record.faceID);
        if (record.localImagePath != null) {
            new File(record.localImagePath).delete();
        }
        FaceSyncDatabase.getInstance(this).deleteFace(record.faceID);
    }

    private void showSyncProgress(Intent intent) {
        int total = intent.getIntExtra(FaceSyncService.EXTRA_TOTAL, 0);
        int current = intent.getIntExtra(FaceSyncService.EXTRA_CURRENT, 0);
        int success = intent.getIntExtra(FaceSyncService.EXTRA_SUCCESS, 0);
        int failed = intent.getIntExtra(FaceSyncService.EXTRA_FAILED, 0);
        String message = intent.getStringExtra(FaceSyncService.EXTRA_MESSAGE);
        showSyncProgress(total, current, success, failed, message);
    }

    private void showSyncProgress(int total, int current, int success,
                                  int failed, String message) {
        if (syncProgressDialog == null) {
            syncProgressDialog = new ProgressDialog(this);
            syncProgressDialog.setTitle("同步人脸数据");
            syncProgressDialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
            syncProgressDialog.setCancelable(false);
        }
        syncProgressDialog.setIndeterminate(total <= 0);
        syncProgressDialog.setMax(Math.max(total, 1));
        syncProgressDialog.setProgress(Math.min(current, Math.max(total, 1)));
        syncProgressDialog.setMessage((message == null ? "" : message)
                + "\n成功：" + success + "  失败：" + failed);
        if (!isFinishing() && !syncProgressDialog.isShowing()) {
            syncProgressDialog.show();
        }
    }

    private void showSyncComplete(Intent intent) {
        int total = intent.getIntExtra(FaceSyncService.EXTRA_TOTAL, 0);
        int success = intent.getIntExtra(FaceSyncService.EXTRA_SUCCESS, 0);
        int failed = intent.getIntExtra(FaceSyncService.EXTRA_FAILED, 0);
        if (syncProgressDialog != null && syncProgressDialog.isShowing()) {
            syncProgressDialog.setIndeterminate(false);
            syncProgressDialog.setMax(Math.max(total, 1));
            syncProgressDialog.setProgress(Math.max(total, 1));
            syncProgressDialog.setMessage("同步完成\n成功：" + success + "  失败：" + failed);
            syncProgressDialog.dismiss();
        }
        Toast.makeText(this, "同步完成，成功：" + success + "，失败：" + failed,
                Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        if (broadcastManager != null) {
            broadcastManager.unregisterReceiver(dataChangedReceiver);
        }
        if (syncProgressDialog != null && syncProgressDialog.isShowing()) {
            syncProgressDialog.dismiss();
        }
        super.onDestroy();
    }

}
