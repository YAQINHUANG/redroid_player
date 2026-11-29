package `is`.xyz.mpv.archive

enum class ArchivePreflightState {
    IDLE,
    INSPECTING,
    PASSWORD_REQUIRED,
    CONFIRMABLE,
    SUBMITTED,
    FAILED,
    CANCELED
}

/**
 * 预检状态机。每次请求有独立 generation，目录切换或旧 JNI 回调不能覆盖当前页面。
 */
class ArchivePreflightController(
    private val inspect: suspend (CharArray?) -> ArchiveContractResult<ArchiveInspection>
) {
    @Volatile
    var state: ArchivePreflightState = ArchivePreflightState.IDLE
        private set

    @Volatile
    var generation: Long = 0L
        private set

    var inspection: ArchiveInspection? = null
        private set

    @Volatile
    var failureCode: ArchiveErrorCode? = null
        private set

    suspend fun begin(): ArchivePreflightState {
        if (state != ArchivePreflightState.IDLE) return state
        state = ArchivePreflightState.INSPECTING
        val requestGeneration = ++generation
        val result = inspect(null)
        acceptResult(requestGeneration, result)
        return state
    }

    suspend fun submitPassword(secret: ArchivePasswordSecret): ArchivePreflightState {
        if (state != ArchivePreflightState.PASSWORD_REQUIRED) return state
        state = ArchivePreflightState.INSPECTING
        val requestGeneration = ++generation
        val password = secret.copyForNative()
        try {
            acceptResult(requestGeneration, inspect(password))
        } finally {
            password.fill('\u0000')
        }
        return state
    }

    suspend fun verifyContentPassword(
        secret: ArchivePasswordSecret,
        verify: suspend (ArchiveInspection, CharArray) -> ArchiveContractResult<ArchiveInspection>
    ): ArchivePreflightState {
        if (state != ArchivePreflightState.CONFIRMABLE && state != ArchivePreflightState.PASSWORD_REQUIRED) {
            return state
        }
        val expected = inspection ?: return state
        state = ArchivePreflightState.INSPECTING
        val requestGeneration = ++generation
        val password = secret.copyForNative()
        try {
            val result = if (password.isEmpty()) {
                ArchiveContractResult.Failure(ArchiveErrorCode.PASSWORD_REQUIRED)
            } else {
                verify(expected, password)
            }
            acceptResult(
                requestGeneration,
                if (result is ArchiveContractResult.Success && result.value != expected)
                    ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
                else result
            )
        } finally {
            password.fill('\u0000')
        }
        return state
    }

    /** 仅接受当前 generation 且仍在等待 Native 的结果。 */
    @Synchronized
    fun acceptResult(
        resultGeneration: Long,
        result: ArchiveContractResult<ArchiveInspection>
    ): Boolean {
        if (resultGeneration != generation || state != ArchivePreflightState.INSPECTING) return false
        when (result) {
            is ArchiveContractResult.Success -> {
                inspection = result.value
                failureCode = null
                state = ArchivePreflightState.CONFIRMABLE
            }
            is ArchiveContractResult.Failure -> {
                failureCode = result.code
                state = when (result.code) {
                    ArchiveErrorCode.PASSWORD_REQUIRED,
                    ArchiveErrorCode.WRONG_PASSWORD -> ArchivePreflightState.PASSWORD_REQUIRED
                    ArchiveErrorCode.CANCELED -> ArchivePreflightState.CANCELED
                    else -> ArchivePreflightState.FAILED
                }
            }
        }
        return true
    }

    @Synchronized
    fun submit(): Boolean {
        if (state != ArchivePreflightState.CONFIRMABLE || inspection == null) return false
        state = ArchivePreflightState.SUBMITTED
        return true
    }

    @Synchronized
    fun cancel() {
        if (state != ArchivePreflightState.SUBMITTED) state = ArchivePreflightState.CANCELED
        generation += 1
    }
}
