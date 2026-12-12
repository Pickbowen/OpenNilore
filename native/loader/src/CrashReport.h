#pragma once

#include <QString>

namespace loader {

struct CrashReportInput {
    unsigned long pid = 0;
    QString targetName;
    QString commandLine;
    QString error;
    qint64  elapsedMs = -1;
};

QString buildCrashReport(const CrashReportInput& in);

}
