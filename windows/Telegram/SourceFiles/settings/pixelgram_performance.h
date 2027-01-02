#pragma once

namespace PixelGram {

[[nodiscard]] bool LiteMode();
[[nodiscard]] rpl::producer<bool> LiteModeValue();
void SetLiteMode(bool enabled);
[[nodiscard]] bool InitialSetupDone();
void FinishInitialSetup();

} // namespace PixelGram
