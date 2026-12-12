#include "CrashReportDialog.h"

#include "UiTheme.h"

#include <QApplication>
#include <QFont>
#include <QFontDatabase>
#include <QFontMetrics>
#include <QHBoxLayout>
#include <QKeyEvent>
#include <QLabel>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QPlainTextEdit>
#include <QPropertyAnimation>
#include <QPushButton>
#include <QScreen>
#include <QVBoxLayout>

namespace loader {

namespace {
constexpr int kRadius   = 12;
constexpr int kStrip    = 3;
constexpr int kPadX     = 18;
constexpr int kPadTop   = 16;
constexpr int kPadBot   = 14;
constexpr int kDefaultW = 880;
constexpr int kDefaultH = 600;
constexpr int kMinW     = 520;
constexpr int kMinH     = 360;
}

CrashReportDialog::CrashReportDialog(const QString& headline, const QString& summary,
                                     const QString& body, QWidget* parent)
        : QWidget(parent) {
    setWindowFlags(Qt::FramelessWindowHint | Qt::Dialog | Qt::WindowStaysOnTopHint);
    setAttribute(Qt::WA_TranslucentBackground);
    setAttribute(Qt::WA_DeleteOnClose);
    setWindowModality(Qt::ApplicationModal);
    setWindowTitle(headline);

    headline_ = new QLabel(headline, this);
    QFont titleFont(ui::uiFontFamily());
    titleFont.setPixelSize(15);
    titleFont.setWeight(QFont::DemiBold);
    headline_->setFont(titleFont);
    headline_->setStyleSheet(QStringLiteral("color:%1;").arg(ui::danger().name()));

    summary_ = new QLabel(summary, this);
    QFont summaryFont(ui::uiFontFamily());
    summaryFont.setPixelSize(12);
    summary_->setFont(summaryFont);
    summary_->setStyleSheet(QStringLiteral("color:%1;").arg(ui::textSecondary().name()));
    summary_->setWordWrap(false);
    summary_->setTextInteractionFlags(Qt::TextSelectableByMouse);

    body_ = new QPlainTextEdit(this);
    body_->setReadOnly(true);
    body_->setPlainText(body);
    body_->setLineWrapMode(QPlainTextEdit::NoWrap);
    QFont mono = QFontDatabase::systemFont(QFontDatabase::FixedFont);
    mono.setPixelSize(12);
    body_->setFont(mono);
    body_->setStyleSheet(QStringLiteral(
        "QPlainTextEdit{background:%1;color:%2;border:1px solid %3;"
        "border-radius:6px;padding:8px;selection-background-color:%4;}")
        .arg(ui::bgRaised().name(), ui::textBody().name(), ui::line().name(),
             ui::accent().name()));

    confirm_ = new QPushButton(QStringLiteral("确认"), this);
    confirm_->setCursor(Qt::PointingHandCursor);
    confirm_->setFixedHeight(32);
    confirm_->setMinimumWidth(112);
    QFont buttonFont(ui::uiFontFamily());
    buttonFont.setPixelSize(12);
    buttonFont.setWeight(QFont::DemiBold);
    confirm_->setFont(buttonFont);
    confirm_->setStyleSheet(QStringLiteral(
        "QPushButton{background:%1;color:%2;border:none;border-radius:6px;padding:0 22px;}"
        "QPushButton:hover{background:%3;}"
        "QPushButton:pressed{background:%1;}")
        .arg(ui::accent().name(), ui::onAccent().name(), ui::accent().lighter(112).name()));
    connect(confirm_, &QPushButton::clicked, this, &QWidget::close);

    auto* header = new QVBoxLayout();
    header->setContentsMargins(0, 0, 0, 0);
    header->setSpacing(4);
    header->addWidget(headline_);
    header->addWidget(summary_);

    auto* footer = new QHBoxLayout();
    footer->setContentsMargins(0, 0, 0, 0);
    footer->addStretch(1);
    footer->addWidget(confirm_);

    auto* root = new QVBoxLayout(this);
    root->setContentsMargins(kPadX + kStrip, kPadTop, kPadX, kPadBot);
    root->setSpacing(10);
    root->addLayout(header);
    root->addWidget(body_, 1);
    root->addLayout(footer);

    resize(kDefaultW, kDefaultH);
    setMinimumSize(kMinW, kMinH);
    centreOnParent();
}

void CrashReportDialog::centreOnParent() {
    QPoint centre;
    if (QWidget* p = parentWidget()) {
        centre = p->geometry().center();
    } else if (auto* scr = QApplication::primaryScreen()) {
        centre = scr->availableGeometry().center();
    } else {
        return;
    }
    move(centre - QPoint(width() / 2, height() / 2));
}

void CrashReportDialog::present() {
    show();
    raise();
    activateWindow();
    confirm_->setFocus(Qt::OtherFocusReason);

    auto* fade = new QPropertyAnimation(this, "windowOpacity", this);
    fade->setDuration(160);
    fade->setStartValue(0.0);
    fade->setEndValue(1.0);
    fade->start(QAbstractAnimation::DeleteWhenStopped);
}

void CrashReportDialog::paintEvent(QPaintEvent*) {
    QPainter p(this);
    p.setRenderHint(QPainter::Antialiasing);
    p.setRenderHint(QPainter::TextAntialiasing);

    const QRectF rect = QRectF(this->rect()).adjusted(0.5, 0.5, -0.5, -0.5);
    QPainterPath panel;
    panel.addRoundedRect(rect, kRadius, kRadius);
    p.fillPath(panel, ui::bgCard());

    p.save();
    p.setClipPath(panel);
    QPainterPath strip;
    strip.addRoundedRect(QRectF(rect.left(), rect.top(), kStrip + kRadius, rect.height()),
                         kRadius, kRadius);
    p.fillPath(strip, ui::danger());
    p.restore();

    QPen border(ui::lineStrong(), 1.0);
    p.setPen(border);
    p.setBrush(Qt::NoBrush);
    p.drawPath(panel);
}

void CrashReportDialog::keyPressEvent(QKeyEvent* event) {
    switch (event->key()) {
        case Qt::Key_Escape:
        case Qt::Key_Return:
        case Qt::Key_Enter:
            close();
            return;
        default:
            break;
    }
    QWidget::keyPressEvent(event);
}

void CrashReportDialog::mousePressEvent(QMouseEvent* event) {
    if (event->button() == Qt::LeftButton && event->position().y() < kPadTop + 28) {
        dragging_ = true;
        dragOffset_ = event->globalPosition().toPoint() - frameGeometry().topLeft();
        event->accept();
        return;
    }
    QWidget::mousePressEvent(event);
}

void CrashReportDialog::mouseMoveEvent(QMouseEvent* event) {
    if (dragging_ && (event->buttons() & Qt::LeftButton)) {
        move(event->globalPosition().toPoint() - dragOffset_);
        event->accept();
        return;
    }
    QWidget::mouseMoveEvent(event);
}

void CrashReportDialog::mouseReleaseEvent(QMouseEvent* event) {
    dragging_ = false;
    QWidget::mouseReleaseEvent(event);
}

}
