#!/system/bin/sh
su -c "sqlite3 /data/adb/magisk.db 'select * from settings'"
