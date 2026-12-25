# Anon English

本项目与 Codex 共用根目录 AGENTS.md 的四模式构建约定。开始前读取并执行该文件。只改源码时不打包，纯跑测试运行 bash anon.sh test，日常调试包运行 bash anon.sh daily 并按需指定相关测试，正式发布运行 bash anon.sh release。只在用户授权时发布。以当前 Git 仓库为准，不再从旧版 WSL 副本回写源码。

本机请在 WSL 中从 D 盘的 AnonEnglish Git 仓库执行脚本。统一使用 v1.0.0 标准证书，位置与指纹见 AGENTS.md。不要改用 Gemini 旧工程的默认调试证书，不要重新生成签名，不要提交密钥。未经用户要求不要推送或发布。
