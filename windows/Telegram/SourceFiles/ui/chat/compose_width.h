#pragma once

#include "ui/pixelgram_m3_scheme.h"
#include "ui/style/style_core.h"

namespace Ui {

[[nodiscard]] inline int FloatingComposeWidth(int available) {
	const auto inset = style::ConvertScale(
		PixelGram::M3Tokens::ChatBarHorizontalInset);
	return std::max(available - 2 * inset, 0);
}

} // namespace Ui
