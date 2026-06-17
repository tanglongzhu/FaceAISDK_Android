# FaceAISDK Android 展会进场人脸识别单进程保守方案

## 1. 目标

本方案用于展会入口 Android App：

1. 进入 App 后自动同步服务器人脸照片数据。
2. 每 30 秒后台同步一次。
3. 后端继续下发图片 URL，客户端负责下载、解码、提取 feature 并入库。
4. 识别页持续工作，不因后台同步主动暂停。
5. 识别成功后抓拍低质量现场图，转 Base64 调用核销接口。
6. 网络失败时本地缓存核销记录，并自动补传。
7. 数据管理页可手动同步、清除全部数据，并展示核销状态。

## 2. 模块边界

功能代码仅放在 `app` module 内，不修改 `FaceSDKLib`。

复用 `FaceSDKLib` 的公开能力：

- `FaceSDKConfig`
- `Image2FaceFeature`
- `FaceSearchFeatureManger`
- `FaceSearchEngine`

新增能力放在 `app/src/main`：

- EasyHttp 网络配置与 API 类
- `FaceSyncService`
- SQLiteOpenHelper 本地数据库
- 核销上传队列
- 数据管理页 item 布局
- 明文 HTTP 网络安全配置

## 3. 网络接口

### 3.1 EasyHttp 配置

在 `FaceApplication.onCreate()` 初始化 EasyHttp：

- Host：`http://htb-api-test.bangbanghu.com.cn/`
- 请求体：JSON
- 请求框架：EasyHttp
- 图片批量下载：`EasyHttp.download`

Android 9+ 明文 HTTP 通过 `network_security_config.xml` 仅放开测试域名。

### 3.2 拉取人脸数据

接口：

```text
POST http://htb-api-test.bangbanghu.com.cn/exhibition-api/data/appListFaceSyncData
```

响应：

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": [
    {
      "face_img_url": "https://example.com/face.jpg",
      "user_name": "姓名",
      "user_id": "210"
    }
  ]
}
```

映射关系：

- `user_id` -> `faceID`
- `user_name` -> `faceName`
- `face_img_url` -> `faceImgUrl`

`code=200` 表示拉取成功。

### 3.3 核销接口

接口：

```text
POST http://htb-api-test.bangbanghu.com.cn/exhibition-api/callback/verifyRecord
```

请求 JSON：

```json
{
  "user_id": "01",
  "face_img": "低质量抓拍图 Base64",
  "timestamp": 1781677800000,
  "pass_status": 0,
  "device_id": "bbh_exhibition_app"
}
```

`code=0` 表示核销成功。

## 4. 本地数据

使用 SQLiteOpenHelper，不引入 Room，避免额外编译配置。

### 4.1 face_sync_state

保存服务器人脸数据、本地入库状态和核销状态。

关键字段：

- `face_id`
- `face_name`
- `face_img_url`
- `local_image_path`
- `sync_status`
- `verified_status`
- `feature_update_time`
- `verified_time`
- `last_error`

同步规则：

- 本地没有 `faceID`：下载图片并入库。
- 本地已有 `faceID`，且 `faceImgUrl` 相同且已入库：跳过下载和入库。
- 本地已有 `faceID`，但 `faceImgUrl` 不同：重新下载、提取 feature、入库，并更新 URL。

### 4.2 verify_upload_queue

保存核销上传队列。

关键字段：

- `face_id`
- `capture_image_path`
- `timestamp`
- `pass_status`
- `device_id`
- `score`
- `liveness`
- `status`
- `retry_count`
- `next_retry_at`
- `last_error`

识别成功后先写入队列，再异步上报。上报失败时保留队列，按退避时间补传。

## 5. 同步流程

`WelcomeActivity` 启动后调用 `FaceSyncService.start(context, true)`：

1. 启动 `FaceSyncService`。
2. 立即执行一次同步。
3. 页面通过 ProgressBar 对话框展示同步进度。
4. Service 后续每 30 秒自动同步一次。

`FaceSyncService` 单线程执行：

1. POST 拉取服务器人脸数据。
2. 遍历 `data`。
3. 查询 SQLite 判断是否需要下载和入库。
4. 使用 `EasyHttp.download` 下载图片。
5. 限制尺寸解码 Bitmap。
6. 调用 `Image2FaceFeature.getFaceFeatureByBitmap()` 提取 feature。
7. 调用 `FaceSearchFeatureManger.insertFeatures()` 入库。
8. 入库成功后更新 SQLite。
9. 发送“人脸库已更新”本地广播。
10. 触发核销队列补传。

同步任务使用 `AtomicBoolean` 防止重叠。若一轮同步超过 30 秒，下一轮跳过。

## 6. 识别与核销

`EntryFaceSearchActivity` 只负责识别和核销触发：

1. `FaceSearchEngine.runSearchWithImageProxy()` 持续运行。
2. 后台同步不发送暂停识别广播。
3. 新人脸入库后，识别页收到本地广播，1.5 秒 debounce 后刷新搜索参数。
4. `onMostSimilar()` 识别到 `faceID` 后调用核销管理器。

核销防抖：

- 已核销的 `faceID` 不再请求接口。
- 同一 `faceID` 已有 pending / uploading / failed 队列记录时不重复入队。
- 进程内再用 in-flight 集合防止连续回调重复入队。

核销成功：

1. `verifyRecord` 返回 `code=0`。
2. 删除队列记录。
3. 标记 `face_sync_state.verified_status=1`。
4. 删除低质量抓拍缓存。
5. 通知管理页刷新。

## 7. 数据管理页

`EntryFaceSearchDataMangerActivity` 从 SQLite 读取数据。

列表展示：

- 人脸图
- 姓名 / faceID
- 入库状态
- 核销状态：已核销 / 未核销

菜单 `R.menu.bbh_menu`：

- `photo_sycn`：手动触发 `FaceSyncService.start(context, true)`
- `photo_delete`：清空本地人脸库、图片缓存、抓拍图、SQLite 状态和核销队列

长按单人：

- 删除 SDK feature
- 删除本地人脸图
- 删除 SQLite 中该 `faceID`
- 删除该人员未完成核销队列

## 8. 清理策略

展会结束一键清理：

1. `FaceSDKConfig.clearAllFaceSearchData(context)`
2. 清空 `face_sync_state`
3. 清空 `verify_upload_queue`
4. 删除 `files/FaceAI/SyncSource`
5. 删除 `files/FaceAI/Captures`

## 9. 风险与约束

1. 单进程同步仍会和识别共享 CPU / SDK 算法资源，所以图片处理必须单线程。
2. 后台同步追求稳定，不追求最快导入。
3. 新人脸入库后允许秒级延迟参与识别。
4. 如果后续人脸量很大，建议后端改为下发同版本 SDK feature，客户端只做轻量入库。
