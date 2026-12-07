# 布仓

布仓是一个离线 Android 布料台账。当前开发版本支持登记布料、按名称和别名搜索、用量扣减和查看记录。库存数据保存在设备本地。

## 当前功能

- 面料、里料和衬料分类，支持登记型号、别名及存放位置。
- 按米、匹、块或平方米计量，支持余量未知和筛选已用完条目。
- 扣减前显示剩余量，Room 事务同时更新余量和用量记录。
- 窄窗口用网格和弹窗，宽窗口显示库存与详情双栏。

照片、备份恢复及 WebDAV 属于后续开发。最低 API 23 尚待设备验证。

## 构建

使用 JDK 17、Gradle 8.9 和 Android SDK 35。可在 Android Studio 打开项目，也可在项目根目录运行以下命令。

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。
