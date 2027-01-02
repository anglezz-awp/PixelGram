#pragma once

#include "base/basic_types.h"
#include "settings/settings_type.h"

namespace Window {
class SessionController;
} // namespace Window

namespace Settings {

[[nodiscard]] Type PixelGramPluginsId();
void ShowPixelGramPluginsWindow(not_null<Window::SessionController*> controller);

} // namespace Settings
