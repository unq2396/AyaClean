<div align="center">
  <img src="app/src/main/res/drawable-nodpi/ayaclean_icon.webp" width="96" alt="AyaClean 图标">
  <h1>AyaClean</h1>
  <p>在 Android 手机上逐张挑选照片，按组对比相似画面，最后集中确认删除。</p>
  <p>Android 8.0+ · Kotlin · 版本 1.0.0</p>
</div>

## 第一次整理照片

1. 打开 AyaClean，授予照片访问权限。先选一个相册或月份，从一小批照片开始。
2. 在「清理」页左右滑动浏览，点击照片全屏查看。想保留就继续浏览，想删除就向上滑动。
3. 打开「垃圾箱」复查。误选的照片可以点「恢复」，也可以在清理时撤销上一步。
4. 确认剩下的照片都不再需要后，点击「全部删除」。

> **上滑只做标记，不会释放存储空间。** AyaClean 的垃圾箱是本地待删除清单，只记录照片的系统标识和加入时间。原图仍在设备上，其他图库仍可能显示它。「恢复」会取消标记，无法找回已永久删除的文件。

执行「全部删除」时，不同系统版本的行为有所区别。

| 系统版本 | 删除流程 |
| --- | --- |
| Android 11 及以上 | 应用向系统提交删除请求，在系统对话框中确认或取消。 |
| Android 8–10 | 应用直接尝试删除有权限操作的文件。点击前请完成复查，系统可能不会再次询问。 |

## 怎样挑出连拍中值得保留的一张

在「清理」页选择相册和月份，打开「相似照片检测」。AyaClean 在设备上计算照片的感知哈希，用它比较画面，再根据你选择的时间和地点条件分组。

| 筛选条件 | 如何调整 |
| --- | --- |
| 相似度阈值（50%–95%） | 调高后只匹配更接近的画面。如果同一组混入太多不同照片，可以先提高阈值。 |
| 拍摄时间 | 整理连拍时缩短时间间隔。查找跨天保存的相似图片时关闭时间限制。 |
| 拍摄地点 | 按拍摄位置之间的距离筛选。截图或转存图片常常没有位置数据，可允许缺少位置信息的照片参与比较。 |

点选同组缩略图，放大查看表情、对焦和细节，再上滑标记不需要的照片。相似度只反映画面的接近程度，无法判断哪张更清晰。退出检测后，本次分组结果会清除。

## 批量整理与缓存

- **相册**支持按日期定位、长按多选和拖动框选。选中后可移动到其他相册，或批量加入垃圾箱。
- **设置**中可以启用「后台构建缓存」，提前计算照片哈希。首次处理大量照片可能耗时较长，可查看进度、已缓存张数和空间占用。
- 新增照片后可点「刷新缓存」。如需释放缓存空间，等构建结束后点「清除缓存」。此操作只清除哈希数据，后续检测会重新计算。

## 权限与隐私

应用通过 Android 的 MediaStore 读取系统图库。照片比对在本机完成，当前版本未声明网络权限。使用系统分享功能时，由你选择接收照片的应用。

| 权限 | 用途 |
| --- | --- |
| 照片与存储 | Android 13 起读取图片，旧版系统使用存储权限。Android 10 及以下还声明写入权限，用于修改或删除文件。 |
| 媒体位置信息 | 读取照片中已有的拍摄坐标，用于距离筛选。无需获取手机的实时位置。 |
| 通知、前台服务与唤醒锁 | 在后台计算哈希并显示进度。系统省电策略可能延迟或暂停构建。 |

如果图库中缺少照片，请先检查系统是否仅向 AyaClean 授权了部分照片，再检查当前相册、月份和垃圾箱中的待删除清单。

## 从源码构建

准备 JDK 17、Android SDK Platform 36 和 Build Tools 36.0.0。通过 Android Studio 配置 SDK 路径，或设置环境变量 `ANDROID_HOME`。仓库自带 Gradle Wrapper，首次构建时会自动下载 Gradle 8.14 并校验 SHA-256，无需单独安装 Gradle。

在项目根目录执行以下命令。调试签名使用项目根目录下的 `qcleaner-debug.keystore`。如果已有该文件，跳过生成步骤。

```sh
keytool -genkeypair -keystore qcleaner-debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

选择对应平台的命令构建调试版。若已连接开启 USB 调试的设备，也可以直接运行安装命令。

| 平台 | 构建 APK | 构建并安装 |
| --- | --- | --- |
| Windows PowerShell | `.\gradlew.bat :app:assembleDebug` | `.\gradlew.bat :app:installDebug` |
| macOS / Linux | `./gradlew :app:assembleDebug` | `./gradlew :app:installDebug` |

生成的 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。上述密钥仅供本地调试使用。

## 源码导览

| 入口 | 职责 |
| --- | --- |
| [MainActivity.kt](app/src/main/kotlin/com/ayaclean/MainActivity.kt) | 页面切换、手势、照片预览和删除确认 |
| [MediaRepository.kt](app/src/main/kotlin/com/ayaclean/MediaRepository.kt) | 查询系统图库和相册 |
| [SimilarityDetector.kt](app/src/main/kotlin/com/ayaclean/SimilarityDetector.kt) | 计算感知哈希、比较照片并分组 |
| [PhotoHashCache.kt](app/src/main/kotlin/com/ayaclean/PhotoHashCache.kt) · [CacheBuildForegroundService.kt](app/src/main/kotlin/com/ayaclean/CacheBuildForegroundService.kt) | 存储哈希和后台构建缓存 |
| [TrashStore.kt](app/src/main/kotlin/com/ayaclean/TrashStore.kt) | 保存待删除清单和加入时间 |

## 许可证

Copyright © 2026 unq2396

AyaClean 的原创代码采用 [GNU 通用公共许可证第 3 版](LICENSE)（`GPL-3.0-only`）授权。你可以使用、修改和分发本项目，包括商业使用。分发修改后的程序时，请保留相关版权和许可声明，注明所做的修改，并按 GPL 第 3 版授权。分发 APK 时，请按许可证要求向接收者提供对应的完整源码。

此授权也适用于 [v1.0.0 的 AyaClean 源码](https://github.com/unq2396/AyaClean/tree/v1.0.0)。第三方依赖遵循各自的许可证。
