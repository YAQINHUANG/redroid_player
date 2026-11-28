# 有限 Native sanitizer 尝试的环境失败

固定源基线：`ccba27f067d138cd4b6b9cd92bc27125f8aa723f`。

本目录逐字节保留本轮一次尝试的[原始结果](original-results.json)、[编译输出](compile.log)、[运行输出](run.log)和[原执行脚本](original-attempt.py)。原脚本中的绝对路径是本轮工作区，不是面向其他机器的构建入口。

第一项archive_smb_io以AddressSanitizer/UndefinedBehaviorSanitizer编译成功，运行退出1；LeakSanitizer报告自身无法在ptrace环境下工作。原runner状态`FAIL_HOST_SELECTED_SUITE`没有被覆盖；解释应为**运行环境阻断，sanitizer门没有通过**。这不证明产品内存泄漏，也不能将编译成功或未看到其他诊断当成ASan/UBSan通过。

首错后停止，其余10个选定套件记`NOT_RUN_AFTER_FIRST_FAILURE`。没有禁用LeakSanitizer重跑，没有将失败改为通过。另一个无sanitizer的归档反例实验具有独立目的与结果，不能替代本项门禁。

本目录没有二进制；没有APK、真实SMB、Native/JNI整合、设备或Release结果。
