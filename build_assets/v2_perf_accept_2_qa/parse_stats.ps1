# parse_stats.ps1 - 解析 uiautomator dump XML 提取 TextView 文本
# 用途：从 adb exec-out uiautomator dump /dev/tty 输出中提取 statsTextView + HUD TextView 文本

# 解析 uiautomator dump XML，提取指定 resource-id 的 text 属性
# 参数：$XmlContent - uiautomator dump XML 字符串
# 返回：hashtable，key=resource-id，value=text
function Parse-UiAutomatorDump {
    param([string]$XmlContent)

    $result = @{}

    if ([string]::IsNullOrWhiteSpace($XmlContent)) {
        return $result
    }

    try {
        [xml]$xml = $XmlContent
        $nodes = $xml.SelectNodes("//node")
        foreach ($node in $nodes) {
            $resId = $node.GetAttribute('resource-id')
            $text = $node.GetAttribute('text')
            if ($resId -and $text) {
                $result[$resId] = $text
            }
        }
    }
    catch {
        # XML 解析失败时尝试正则匹配
        $matches = [regex]::Matches($XmlContent, 'resource-id="([^"]*)"[^>]*text="([^"]*)"')
        foreach ($m in $matches) {
            $result[$m.Groups[1].Value] = $m.Groups[2].Value
        }
    }

    return $result
}

# 从 statsTextView 文本中提取 estimated-vf-fps 数值
# 格式示例："FPS: 23.97" 或 "帧率: 23.97" 或 "23.97 fps"
function Extract-Fps {
    param([string]$Text)

    if ([string]::IsNullOrWhiteSpace($Text)) {
        return $null
    }

    # 匹配浮点数
    $match = [regex]::Match($Text, '(\d+\.?\d*)')
    if ($match.Success) {
        return [double]$match.Groups[1].Value
    }
    return $null
}

# 从 HUD TextView 文本中提取丢帧计数值
# 格式示例："Dropped: 5" 或 "丢帧: 5" 或 "5"
function Extract-DropCount {
    param([string]$Text)

    if ([string]::IsNullOrWhiteSpace($Text)) {
        return $null
    }

    # 匹配整数
    $match = [regex]::Match($Text, '(\d+)')
    if ($match.Success) {
        return [int]$match.Groups[1].Value
    }
    return $null
}

# 从 top 命令输出中提取 CPU 占用百分比
# Android toybox top -b 示例（行首可能有空格）：
#   " 5881 u0_a96       10 -10  14G 474M 118M S 92.0   3.0   2:10.09 is.xyz.mpv"
# 列：PID USER PR NI VIRT RES SHR S[%CPU] %MEM TIME+ ARGS
function Extract-CpuPct {
    param([string]$TopLine)

    if ([string]::IsNullOrWhiteSpace($TopLine)) {
        return $null
    }

    # Trim 避免行首空格产生空 parts[0] 导致列偏移
    $parts = @($TopLine.Trim() -split '\s+')
    if ($parts.Length -ge 9) {
        # 标准 toybox：index 7 = 状态字母(S/R/D)，index 8 = %CPU
        $cpuStr = $parts[8]
        if ($cpuStr -match '^\d+\.?\d*$') {
            return [double]$cpuStr
        }
        # 兼容带 % 的变体
        if ($cpuStr -match '^(\d+\.?\d*)%$') {
            return [double]$Matches[1]
        }
    }

    # 备选：状态字母后紧跟浮点 CPU%（最稳妥）
    $match = [regex]::Match($TopLine, '\b[A-Z]\s+(\d+\.?\d*)\s+\d+\.?\d*\s+')
    if ($match.Success) {
        return [double]$match.Groups[1].Value
    }

    # 再备选：显式百分号
    $match2 = [regex]::Match($TopLine, '(\d+\.?\d*)\s*%')
    if ($match2.Success) {
        return [double]$match2.Groups[1].Value
    }

    return $null
}
