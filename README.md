# 布仓

安卓正式版：[GitHub Releases](https://github.com/cainiao47/bucang/releases)。从同签名测试包升级前，可先在设置里导出一份 ZIP 完整备份。

布仓是纯安卓的离线布料台账，支持按米、码、块或平方米登记，拍照、快速扣减、批量移动、归档以及 ZIP 和 WebDAV 备份。0.9.0 增加三级分类与联动筛选，可分别设置本地和 WebDAV 的自动备份计划。

1.0.1 提供「WM极简」和「拟物」两套界面风格。在「设置 → 外观」顶部选择，并通过「重启并应用」完成切换。

0.9.5 增加存放位置列表管理、独立的本地自动备份恢复入口、每天首次打开时备份、面积长宽录入和带照片的用布记录。

## 在 Windows 上构建

只需要给手机传 APK 时，可用 Windows PowerShell 在项目目录运行 `./build-phone-apk.ps1 -AndroidSdk H:\Android\Sdk`。脚本会复用 SDK 和本地 JDK，下载并校验 Gradle 8.9，跑单测、打包和验签，然后生成 `app/build/outputs/phone/bucang-1.0.1-debug.apk`。首次须在可访问 Gradle、Google Maven 和 Maven Central 的环境运行。缺少 SDK 时，可通过 Android Studio 的 SDK Manager 安装到 `H:\Android\Sdk`。

1. 在 Android Studio 打开 `H:\CodexSpace\Project\BuCang`。
2. SDK Manager 安装 Android SDK Platform 35、Build Tools 35.0.0 和 Platform-Tools。做模拟器测试时再安装 Android Emulator 及系统镜像。
3. 在 **Settings → Build, Execution, Deployment → Build Tools → Gradle** 选择 Gradle 8.9 和 JDK 17。当前仓库使用单独安装的 Gradle。
4. 在项目根目录运行以下命令。Gradle 需要首次下载插件和依赖。

```powershell
gradle :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。正式版使用脚本的 `-Release -ReleaseKeystore <路径> -ReleaseKeyAlias <别名>` 参数，通过本地环境变量 `BUCANG_STORE_PASSWORD` 和 `BUCANG_KEY_PASSWORD` 提供签名口令。签名密钥应保存在仓库以外的受保护位置，后续 GitHub 发行需沿用同一签名才能覆盖安装。

1.0.1 的应用版本码为 27，沿用数据库版本 6。ZIP 写入格式 7，支持恢复格式 4 至 7。格式 7 可保存清空回收站后断开链接的拆分流水，请用 0.9.9 或更新版本恢复。0.8.2 及更早的测试库存首次打开时会重建。

## 在电脑上怎么测

- **界面和尺寸：** Android Studio 的 Device Manager 建一个 API 35 的 Pixel 手机和一个平板或可调整大小的设备。点 Run 即可从电脑操作，检查竖屏、横屏、分屏、大字体和深浅色。最低兼容性再用 API 23 的镜像做冷启动和录入验证。
- **真实相机、照片和文件：** 用 USB 连接一台 Android 手机，在手机的开发者选项打开 USB 调试并确认电脑的调试授权。Android Studio 选择该设备后点 Run，也可用 Running Devices 在电脑操作真机。
- **磁盘位置：** SDK Location 可选 `H:\Android\Sdk`。在启动 Android Studio 前，将用户环境变量 `ANDROID_AVD_HOME` 设置为 `H:\Android\avd`，将 `GRADLE_USER_HOME` 设为 `H:\Android\gradle`。Windows 模拟器使用 Windows Hypervisor Platform，先确认 BIOS 虚拟化可用。

### 首轮验收

| 场景 | 要看到的结果 |
|---|---|
| 录入和重启 | 新建 2.35 米的衬料，编辑位置和说明，重启后仍在。 |
| 用量及边界 | 用掉 35 厘米剩 2 米，撤销一次；超过余量时不能提交。 |
| 多单位 | 按码录入小数，按块录入整数，按 45 × 30 cm 录入得到 0.135 m²。 |
| 低库存与归档 | 设置 2 米提醒，扣到 2 米后可在低库存筛选中找到；归档后从默认列表隐藏，移出归档后余量和流水仍在。 |
| 复制资料与查找 | 复制一款布料并填写新余量，原条目余量不变；用跨字段关键词及单位筛选找到两条记录。 |
| 批量操作 | 筛选后全选当前结果，批量移动位置和归档。验证筛选外条目不受影响，取消操作无变更，归档后可批量移出。 |
| 照片 | 相册选多图，拍照，设封面和打开大图；横屏或回到库存仍可查看。 |
| 备份 | 导出含照片和用量的 ZIP，导入时先确认数量；损坏文件不得清空原库存。 |
| WebDAV | 自备 HTTPS 服务端，测试连接、上传、历史列表、下载恢复和错误密码。 |
| 桌面与布局 | 在手机和平板看封面、设置、用布界面。验证 Android 13+ 的主题图标。 |
| 配色和使用记录 | 切换预设与自定义配色，核对浅色和深色下的标题栏、选中按钮和弹窗。打开条目的「使用记录」，核对时间和余量，撤销最近一次用布并返回详情。 |
| 自定义背景 | 通过「设置 → 外观 → 自定义背景」选图。检查首页筛选区上方仍清晰，图片左右铺满且上下渐隐，横条、方块和宽屏详情易读。 |
| 尺寸、余料与废纸篓 | 登记有幅宽的卷料和有长宽的余料。按尺寸筛选，拆一段整幅卷料按面积登记，核对扣减和来源，再移入废纸篓并恢复。 |
| 盘点表 | 通过「设置 → 本地备份」导出 CSV，核对尺寸、标签、状态与来源编号。 |
| 分类管理 | 在「库存偏好 → 管理布料类型」添加、改名、删除类型，并在筛选里按来源、分类和类型查找。 |
| 自动备份 | 在本地备份与 WebDAV 页面选择每日或每周、目录及保留数。连续保存并立即备份，检查清理范围与恢复预览。 |

在未提供 WebDAV 测试账户和实体设备的情况下，相关验收保持待测。Windows 构建与运行可参考 [Android Emulator](https://developer.android.com/studio/run/managing-avds) 和 [真机调试](https://developer.android.com/studio/run/device)。
