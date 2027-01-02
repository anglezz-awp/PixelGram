/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#pragma once

#include <QtCore/QString>
#include <vector>
#include <base/basic_types.h>
#include "settings/settings_type.h"

namespace Window {
class SessionController;
} // namespace Window

namespace Settings {

namespace Builder {
struct SearchEntry;
} // namespace Builder

[[nodiscard]] Type PixelGramId();
[[nodiscard]] Type PixelGramGhostId();
[[nodiscard]] Type PixelGramSpyId();
[[nodiscard]] Type PixelGramSpyArchiveId();
[[nodiscard]] Type PixelGramAppearanceId();
[[nodiscard]] Type PixelGramChatsId();
[[nodiscard]] Type PixelGramOtherId();
[[nodiscard]] Type PixelGramLinkGuardId();
[[nodiscard]] Type PixelGramAutoReplyId();
[[nodiscard]] Type PixelGramPluginsId();

[[nodiscard]] std::vector<Builder::SearchEntry> PixelGramSearchEntries();
[[nodiscard]] QString PixelGramSectionSubtitle(Type sectionId);
[[nodiscard]] bool PixelGramHandleSearchAction(
	not_null<Window::SessionController*> controller,
	const QString &controlId);

void ShowPeerSpyArchive(
	not_null<Window::SessionController*> controller,
	uint64 peerId,
	const QString &peerTitle);

} // namespace Settings
