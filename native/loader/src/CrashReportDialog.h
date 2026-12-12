#pragma once

#include <QPoint>
#include <QWidget>

class QLabel;
class QPlainTextEdit;
class QPushButton;

namespace loader {

class CrashReportDialog : public QWidget {
    Q_OBJECT

public:
    CrashReportDialog(const QString& headline, const QString& summary,
                      const QString& body, QWidget* parent = nullptr);

    void present();

signals:
    void dismissed();

protected:
    void paintEvent(QPaintEvent*) override;
    void keyPressEvent(QKeyEvent*) override;
    void mousePressEvent(QMouseEvent*) override;
    void mouseMoveEvent(QMouseEvent*) override;
    void mouseReleaseEvent(QMouseEvent*) override;

private:
    void centreOnParent();

    QLabel*         headline_ = nullptr;
    QLabel*         summary_  = nullptr;
    QPlainTextEdit* body_     = nullptr;
    QPushButton*    confirm_  = nullptr;

    QPoint dragOffset_;
    bool   dragging_ = false;
};

}
