# 第三方声明与发布待办

以下是当前仓库已有的声明位置，不构成完整依赖许可证清单。

| 内容 | 声明位置 |
| --- | --- |
| Reorderable | `reorderable/LICENSE`、`reorderable/LICENSE.upstream` |
| Shapes | `shapes/LICENSE` |
| Haze 派生代码 | `app/src/main/assets/licenses/Haze-NOTICE.md` 及同目录许可证 |
| Lyricify 派生协议与算法 | `app/src/main/assets/licenses/Lyricify-NOTICE.md` 及同目录 Apache 许可证 |
| Inter 字体 | `app/src/main/assets/fonts/Inter-OFL.txt` 及同目录说明 |
| AndroidX Media 测试音频 | `app/src/main/assets/audio/README.md`、`LICENSE-media.txt` |

正式公开前还需处理：

- 核实并保留原生库全部实际依赖所要求的许可证、版权和 NOTICE；私有 `ncm-api-rs` 声明为 WTFPL，当前摘要清单不代表已完成所有传递依赖审计。
- 明确 `app/src/main/assets/sing/` 两个模型的再分发授权；现有说明记录了来源和转换方式，没有提供模型许可证。
- 明确 `app/src/main/assets/vinyl/` 的纹理再分发授权；来源网页不是许可证。
- Cirro 自带应用图标保留权利，logo 本体允许按 `BRANDING.md` 使用；其他图像及构建插件所生成资源仍需核实授权范围。

不要将这些第三方文件或闭源二进制统一声明为前端源码许可证。未解决的资源可以在有对应功能降级方案后移出公开分发，不能只删除文件就声称应用仍然完整可用。
