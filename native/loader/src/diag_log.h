#pragma once

#include <QString>

namespace loader::diag {

void start();
void note(const QString& line);
QString dump(int maxLines = 400);

}
