#pragma once

#include <QtCore/QPoint>
#include <QtWidgets/QWidget>

namespace Ui {
class ScrollArea;
class ElasticScroll;
} // namespace Ui

namespace PixelGram {

void InitFxOverlays(not_null<QWidget*> window);
void TriggerAnimTouRipple(const QPoint &globalPos);
void AttachSmoothScroll(not_null<Ui::ScrollArea*> scroll);
void AttachSmoothScroll(not_null<Ui::ElasticScroll*> scroll);
void TriggerChatSwitchReveal(not_null<QWidget*> host);
void TriggerSoftReveal(not_null<QWidget*> host);

} // namespace PixelGram
