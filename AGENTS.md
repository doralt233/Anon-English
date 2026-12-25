# Anon English 开发约定

优先遵循用户当次明确要求。Codex 和 Gemini 共用下列四种模式，按任务选择并在交付时说明实际执行的检查。

- 快速修改。用户只要求改源码、文案、样式，或明确说先不验证、先不打包时，直接编辑源码，不调用 Gradle，不提供旧 APK 冒充新包。`bash anon.sh quick` 仅显示模式，可以省略。
- 纯单元测试。仅需验证测试逻辑而无需输出调试包时，执行 `bash anon.sh test`（全量）或 `bash anon.sh test '*StudyPlanTest'`（定向），跳过 APK 打包与签名；需导出 UI 截图审查时加 `ANON_SCREENSHOTS=1`。
- 日常测试。功能开发、修复或请求测试包时默认执行 `bash anon.sh daily`。已知相关测试时用一次 `bash anon.sh daily '*StudyPlanTest'` 等合适的过滤表达式替代。只交付单份调试包 `build/anon/daily/Anon-English-daily.apk`。大范围数据库、签名或迁移改动增加对应验证。
- 正式发布。用户请求正式版本时检查版本号、兼容性与变更，再用 `bash anon.sh release` 跑完整测试、Lint、设备包构建和签名、资源校验。只交付单份标准签名安装包。发布前确认版本、签名和 SHA-256。仅在用户要求时推送、打标签或发布 GitHub Release，并核对远端结果。

从当前源码仓库根目录执行。Windows 项目通过 WSL 运行。统一通过 `bash anon.sh` 执行构建与测试（脚本已内置低 CPU/IO 优先级、重任务互斥、发布前自动释放空闲守护进程及 R8/Lint 去重），避免绕过脚本直接并发跑重型 `./gradlew` 任务导致 WSL2 内存或桌面卡顿。复用固定 Linux 构建镜像与本机缓存，不要另复制整套工程、编辑镜像、例行 clean、手动关守护进程或强制重跑全部任务。依赖变化且本地未缓存时使用 `ANON_ONLINE=1 bash anon.sh daily` 或对应的 release 重试。不要提交 .anon-build.env、个人配置、签名材料和 APK。具体说明见 BUILDING.md。

## 签名与本机约定

本机开发统一从 WSL 的 D 盘 AnonEnglish Git 仓库运行。Gemini、Antigravity 和 Codex 共用同一份标准证书。正式构建必须使用 v1.0.0 证书，SHA-256 为 `e8d8eaf7a5777b8b483f456b7bb6c4def7e4be06ca606563f75b800f391bd5a0`。签名文件位于 WSL 用户目录 `~/.config/anon-english/standard.keystore`，不要提交、上传、替换或另建签名。不要使用旧 WSL 副本或 `~/.android/debug.keystore` 交付。若缺少原证书请停止交付并说明。日常包与正式包均核对签名，每次只交付一份最新 APK。需要持久 Kotlin 编译服务时请在具备用户缓存写入权限的 WSL 终端构建。提交版本前同步检查 version.json 指向的实际发布文件，未发布时勿提前更新线上清单。
