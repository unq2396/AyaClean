# AyaClean

AyaClean 是一个 Android 照片清理器 MVP：逐张查看系统图库，上滑将照片加入 AyaClean 垃圾箱，在垃圾箱内批量确认删除。

## 当前功能

- MediaStore 图片扫描
- 上滑加入待删除队列
- 保留、撤销上一项操作
- 垃圾箱查看和单张恢复
- 批量删除并使用 Android 系统确认
- 支持 Android 8.0/API 26 及以上

## 构建

使用 Android Studio 打开项目根目录，等待 Gradle 同步后运行 `app`。需要 Android SDK 36 和 JDK 17。

## 删除语义

上滑不会立即删除文件，只会保存照片的 MediaStore URI。点击“全部删除”后，AyaClean 调用 `MediaStore.createDeleteRequest()`，由 Android 系统展示确认对话框；只有用户确认后才永久删除。
