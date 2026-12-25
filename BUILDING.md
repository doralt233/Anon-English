# Anon English 构建

在项目根目录用 Bash 运行。WSL 下需 JDK 17、Android SDK 35、Build Tools 34.0.0 和 Python 3。日常与正式包共用应用 ID，调试包可调试，不作为正式发布附件。

|场景|命令|产物|
|---|---|---|
|快速修改|直接改源码，或 `bash anon.sh quick`|不生成 APK|
|纯单元测试|`bash anon.sh test` 或 `bash anon.sh test '*StudyPlanTest'`|不生成 APK（跳过打包签名）|
|日常调试|`bash anon.sh daily`|build/anon/daily/Anon-English-daily.apk|
|调试并跑指定测试|示例为 `bash anon.sh daily '*StudyPlanTest'`|同上|
|正式发布前检查|`bash anon.sh release`|build/anon/release/Anon-English-release.apk|

单元测试默认开启最多 2 个轻量并行进程（可用 `-PanonTestForks=N` 覆盖）并限制 GC 与 JIT 线程数，Robolectric UI 测试默认跳过 PNG 截图以提速；需要输出视觉审查截图时，使用 `ANON_SCREENSHOTS=1 bash anon.sh test`（或传入 `-Panon.screenshots=true`）。脚本在 WSL 下自动以较低的 CPU/IO 优先级运行 Gradle，减少对前台桌面流畅度的影响；发布模式启动前会自动停止空闲的日常守护进程释放内存，并通过任务互斥锁保证 KSP、Kotlin 编译、单测、Lint 与 R8 严格错峰运行不叠加争抢内存，同时去除与 `lintDebug` 重复的 `lintVitalDevice` 及空测试 KSP 扫描，R8 使用 `proguard-android.txt` 保持代码裁剪与资源压缩并缩短混淆耗时。发布命令运行全量 Debug 单元测试、Android Lint 和 assembleDevice，检查 APK 签名、对齐、包名与资源一致性。不会自动改版本、推送或发布。只有命令成功后才能使用对应产物。正式发布前检查 Git 状态，按版本命名唯一 APK 并验证覆盖升级。现有 device 沿用本机调试签名，不能在新机器上随意重签后替代旧签名。

## 缓存和本机配置

项目启用 Gradle 守护进程、构建缓存、Kotlin 与 KSP 增量编译。日常纯打包还使用 Gradle 配置缓存。每次首次启动、依赖或编译工具变化、修改公共 API、Room Schema、资源或构建脚本时可能需要更长时间。保持相同的 JDK、缓存路径和签名环境。Android Studio 的 Live Edit 只用于支持的 Compose 调试场景。

默认在仓库内构建。可选本机文件 `.anon-build.env` 由 Bash 读取，不入库。仅使用自己信任的配置。WSL 建议在 Linux 文件系统上指定独占、可丢弃的镜像，例如：

```sh
ANON_MIRROR="$HOME/.cache/anon-english/project"
# ANON_OFFLINE=1
# ANON_CERT=已有证书的SHA256十六进制值
```

镜像模式需 rsync、flock。正式构建使用带 -release 后缀的独立镜像，与日常构建共用锁和依赖缓存，分开保存 Kotlin 编译状态。脚本校验文件内容并单向同步，镜像中的多余源码会被清理。请勿将镜像指向个人目录或另一份开发工程。保留 Gradle 和编译中间文件。不要在镜像中改源码。构建报告和测试截图位于实际构建目录的 app/build 下。Room 结构变化时需将生成的 app/schemas 变更核对后带回源码库。

本机可用 ANON_INIT 指定 Gradle 初始化脚本，并用 GRADLE_USER_HOME、ANDROID_HOME、ANDROID_USER_HOME 指定缓存、SDK 和证书所在目录。离线缺依赖时用 `ANON_ONLINE=1 bash anon.sh daily` 重新联网。若本机配置指向已迁移的目录，先更新该配置，尤其注意签名连续性。

## 标准签名

本机 WSL 从 `~/.config/anon-english/standard.keystore` 读取 v1.0.0 既有证书。可用 ANON_SIGNING_FILE 指定同一文件的其他本地路径。Gradle 核对证书指纹。有此文件时 debug 与 device 共用签名，无此文件时独立开发者仍可自行调试，但无法生成标准 device 包。本项目沿用历史调试证书以保持兼容。请自行离线安全备份原文件，勿提交或发送给第三方。不同机器要生成同签名版本必须持有同一原始密钥。

历史 v1.1.0 使用另一张证书。若手机已安装该版，不能用标准版直接覆盖。务必先保存数据并核对备份范围，应用内备份不包含私有录音和 AI 密钥。不要直接卸载。已发布版本的安装包和版本清单不会被本地构建修改。
