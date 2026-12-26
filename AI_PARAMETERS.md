# Anon English 的 AI 参数与兼容说明

适用于 1.4.0，接口资料核对日期为 2026 年 12 月 26 日。

## 怎么看实际参数

进入「我的 → 设置 → AI 服务与学习助手」，选择服务商和模型。「全局默认」是所有模型的起点，有单模型偏好时优先使用。下方的「当前模型实际参数」显示本次请求会采用的值。点击「保存配置」保留偏好。

- 全局温度为 0.7 时，直连 Kimi K3.1 Pro 会提示本次使用 1.0。接口要求固定值，应用会省略对应字段，让模型采用规定值。换到允许设置温度的千问后仍可用 0.7。
- 全局批改上限为 32768 时，OpenRouter 的 GPT-4o mini 最多请求 16384。切回支持更高上限的模型，原来的 32768 仍然有效。
- 默认使用离线模拟。在线精讲默认上限为 4096，批改为 8192。部分接口会把思考过程计入额度。精讲允许在截断时重试或续写，可能产生额外用量。可在设置中关闭自动续写。
- 关闭思考时，应用优先关闭。只能调强度的模型会用允许的低档，必须思考且不能调档的线路会保留服务商要求。模型限制只影响请求，不回写偏好。

## 各接口的处理方式

| 服务与官方资料 | 应用如何适配 |
| --- | --- |
| [月之暗面 Kimi](https://platform.kimi.com/docs/api/models-overview) | K3 系列按强度调节。K2.7 Code 保持思考，K2.6 关闭思考时使用 0.6、开启时使用 1.0。上述模型 Top P 均为 0.95。 |
| [阿里云百炼](https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-chat-completions/) · [Kimi](https://help.aliyun.com/zh/model-studio/kimi-api) · [JSON 支持表](https://help.aliyun.com/zh/model-studio/qwen-structured-output) | 区分百炼部署和带 `kimi/` 前缀的月之暗面直供。直供 K3 沿用最高思考档。千问 3.8 Max 和 Flash 思考时温度至少 0.6。千问 4 Max、3.8 Max 和 Flash 可在思考时请求 JSON。 |
| [OpenRouter 目录](https://openrouter.ai/docs/guides/overview/models) · [思考参数](https://openrouter.ai/docs/guides/best-practices/reasoning-tokens) | 保留原始模型 ID 和路由后缀。手动拉取目录时读取主供应商的输出上限、可用参数和图片输入能力。保存后只保留相关模型的信息。自动与免费路由由平台选择模型。 |
| [硅基流动](https://docs.siliconflow.cn/cn/api-reference/chat-completions/chat-completions) | 按托管接口使用思考开关。普通模型与带 `Pro/` 前缀的模型分别保存参数。升级或导入旧备份会保留原来共用的设置。`Qwen3-8B`、`DeepSeek-V4-Pro`、`GLM-5.3`、`GLM-4-9B` 仅使用文字输入。 |
| [DeepSeek](https://api-docs.deepseek.com/guides/thinking_mode/) | 思考模式不传温度。Flash 思考时 Top P 至少 0.95，非思考时固定 1.0。V4 Pro 仅使用文字输入，且思考时 Top P 同样固定为 1.0。 |
| [智谱 GLM](https://docs.bigmodel.cn/api-reference/模型-api/对话补全) | 温度和 Top P 按接口范围保留两位小数。5.4 和 5.3 Flash 通过低、高档调整推理强度。4.7 Flash、5 和 5 Turbo 可以关闭思考。`glm-4.7-flash`、`glm-4-flash*`、`glm-5`、`glm-5-turbo`、`glm-5.3` 与 `glm-5.2*` 仅使用文字输入。 |
| [OpenAI](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create/) · [Astra](https://developers.openai.com/api/docs/models/gpt-6.3-astra) | 直连 Chat Completions 使用 `max_completion_tokens`。内置 GPT-6 系列省略自定义采样，按型号选择支持的思考强度。 |
| [Google Gemini](https://ai.google.dev/gemini-api/docs/openai) · [思考等级](https://ai.google.dev/gemini-api/docs/thinking) | 使用 OpenAI 兼容协议。内置 5 款 Gemini 模型省略自定义温度与 Top P。Helium 与 3.5 Flash-Lite 能选择最低档，Carbon、Neon、Hydrogen 在要求关闭时使用低档。 |
| [Anthropic Claude](https://platform.claude.com/docs/en/build-with-claude/effort) | 直连走 Messages 协议。内置 5 系列使用 `output_config.effort`，省略自定义温度与 Top P。通过 OpenRouter 调用时改用该平台的参数格式。 |

## 使用边界

- 接口地址、模型 ID、所在地区和账户权限都可能影响可用性。OpenRouter 的目录反映拉取时的平台信息，实际线路可能变化。刷新模型列表可更新信息。未知中转接口保留通用格式（若模型 ID 命中 Kimi K2.5/K2.6/K2.7/K3 系列，仍会按 Kimi 兼容规则省略温度与 Top P 以免上游拒绝）。
- 接口明确拒绝某个可选参数时，应用会在这次操作内尝试兼容请求。不会自动改写保存的模型名、密钥或全局参数。
- 模型目录无需推理请求。在线连接测试、识图、批改和解析会调用所选服务，实际额度以服务商为准。真实学习数据的发送范围可在设置中调整。
- 自动化测试使用本地模拟响应并检查实际发出的参数。没有使用用户密钥逐一调用收费模型。若要核对个人账户，需用该账户在设置页执行「测试连接」。
