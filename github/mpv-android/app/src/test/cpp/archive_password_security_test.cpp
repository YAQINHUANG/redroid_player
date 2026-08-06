#include "archive_extract.h"

#include <cassert>
#include <cstdint>

int main() {
    const uint16_t password[] = {'s', 'e', 'c', 'r', 'e', 't'};
    archive::ArchivePassword value(password, 6);
    assert(value.is_present());
    assert(value.size() == 6);
    value.clear();
    assert(!value.is_present());
    assert(value.size() == 0);
    assert(archive::ArchivePassword::is_valid_length(1024));
    assert(!archive::ArchivePassword::is_valid_length(1025));
    return 0;
}
