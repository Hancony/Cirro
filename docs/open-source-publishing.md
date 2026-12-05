# 前端源码公开发布（非商业授权）

保留当前仓库为私有开发仓库。`API/`、`classic/` 已被 Git 跟踪，已有历史也可能包含原生源码，不能通过新增 `.gitignore` 或删除当前目录来消除历史内容。

## 生成独立快照

运行 Python 脚本 `tools/export_frontend.py`，传入一个仓库外、尚不存在的目标目录，例如 `D:/ASProjects/Cirro-public`。脚本只复制允许的已跟踪前端文件及明确列出的发布文档，不复制 `.git`、Rust 源码、构建输出、IDE 配置、APK、签名文件或 `local.properties`。导出使用当前工作区文件，因此开始前需要检查当前 diff。

先用私有工程的既有构建流程准备两种 ABI 的配套二进制。导出器从 `app/src/main/jniLibs/` 读取音乐和歌词库，从 `app/build/generated/rust-jniLibs/` 读取 classic；它不会自动重建或证明二进制的新旧程度。缺少任何库时会拒绝导出。输出包含摘要清单。

公开快照的 `gradle.properties` 会设置 `cirro.nativeBuild=prebuilt`，私有工程默认继续使用 `source` 模式。搜索分类配置仍使用 `API/ncm-android/resources/source_configuration.json` 这一原有真源，公开目录中的 `API/` 只包含这份非机密配置。

导出器不是脱敏工具。发布前审查完整导出目录、账号相关示例与测试数据，并解决 `THIRD_PARTY_NOTICES.md` 中的资源和 SDK 待办。原创前端采用 PolyForm Noncommercial 1.0.0，仅限许可允许的用途；原生二进制亦仅授权非商业使用。整体授权范围见 `LICENSING.md`，logo 的几何限制见 `LICENSE-LOGO.md`，应用图标和 fork 命名见 `BRANDING.md`。项目应表述为“源码公开、仅限非商业使用”，不标为 OSI 意义上的开源项目。不要将准备稿直接视为已完成发布审查。

网易云适配库另受 `LICENSE-NCM.md` 约束：只改 UI、后端保持原样的非商业 Cirro fork 可以使用；新增音源或修改后端的版本，以及非 Cirro 衍生项目不得使用。导出及再分发必须包含这份许可，不能用前端源码或其他原生库的一般许可替代它。

## 验证与上传

在导出目录配置 SDK，通过 wrapper 验证 `:app:assembleDebug`，并运行适合公开版的纯 JVM 测试。JNI JVM 测试需要另行提供主机库。使用独立工作目录验证，不从原私有目录复制机器配置、缓存或凭据。

`gradle/version-code.txt` 记录当前工作目录下一次打包使用的构建号。`:app:assembleRelease` 和 `:app:bundleRelease` 成功后自动将该值加一。同一次 Gradle 调用同时打包 APK 和 AAB 时，两者共用一个构建号，文件只增加一次。Debug 构建不会增加构建号。正式发版使用同一发行工作目录延续构建号，导出目录的构建只更新该目录自己的文件。

首次在 GitHub 创建一个独立空仓库，在本机配置 Git 提交身份和 GitHub 登录。先保持仓库私有，完成第三方资源及依赖的发布审查后再调整可见性。

以后每次从私有工程运行 `python tools/publish_frontend.py OWNER/REPO`。脚本重新导出当前工作区，将快照更新提交到目标仓库的 `main` 分支。需要其他分支时传 `--branch`，需要先看本次文件变动时传 `--dry-run`。脚本沿用目标仓库自己的历史，保留导出范围以外的文件，例如目标仓库单独维护的 GitHub Actions 工作流。导出范围以内的内容以私有工程为准，包括文件删除。

公开提交默认采用最近一条涉及本次导出变更文件的本地提交标题。找不到相关提交时使用 `Update Cirro frontend snapshot`。`--dry-run` 会显示拟用标题，可用 `--message` 覆盖。自动生成的说明只使用提交标题。

上传只使用临时目录中的独立 Git 仓库。私有工程的 `.git` 目录、分支、标签和历史均不进入 GitHub。脚本推送前端源码和配套 so，APK 仍由发行流程单独发布。
