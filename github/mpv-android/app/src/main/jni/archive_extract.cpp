#include "archive_extract.h"

namespace archive {

ArchivePassword::ArchivePassword(const uint16_t* utf16, size_t count) : utf16_() {
    if (!utf16 || count == 0 || !is_valid_length(count)) return;
    utf16_.assign(utf16, utf16 + count);
}

ArchivePassword::~ArchivePassword() {
    clear();
}

bool ArchivePassword::is_present() const {
    return !utf16_.empty();
}

size_t ArchivePassword::size() const {
    return utf16_.size();
}

const uint16_t* ArchivePassword::data() const {
    return utf16_.empty() ? nullptr : utf16_.data();
}

void ArchivePassword::clear() {
    volatile uint16_t* bytes = utf16_.empty() ? nullptr : &utf16_[0];
    for (size_t index = 0; index < utf16_.size(); ++index) bytes[index] = 0;
    utf16_.clear();
}

}  // namespace archive
