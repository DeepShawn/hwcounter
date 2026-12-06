# LiquidUI 原生适配

iPad 端通过本地 Swift Package 编译 LiquidUI 的原生配色和弹簧。上游版本为 `0ae920091b3b2b18620213ab22f17acbf11f750b`。[DeepShawn/LiquidUI](https://github.com/DeepShawn/LiquidUI/tree/0ae920091b3b2b18620213ab22f17acbf11f750b/native)

`Upstream/spring.hpp` 来自原生核心。`Upstream/palette.hpp` 取自 `native/core/controls.cpp`、`paint.hpp` 和 `showcase.hpp`。SwiftUI 负责应用布局、输入和辅助功能，并从该模块读取配色和动效。[MIT 许可](../HwCounter/Licenses/LiquidUI.txt)
