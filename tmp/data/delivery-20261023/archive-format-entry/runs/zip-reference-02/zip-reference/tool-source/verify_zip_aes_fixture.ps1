param(
 [ValidateSet('Kat','Verify')][string]$Action='Verify',
 [string[]]$Volumes,
 [string]$PlainRoot,
 [string]$Oracle,
 [string]$Report,
 [string]$Password='测试密码甲'
)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$script:stage='初始化'
function Need($condition,[string]$message){if(-not $condition){throw "$script:stage : $message"}}
function Hex([byte[]]$b){[Convert]::ToHexString($b).ToLowerInvariant()}
function Hash([byte[]]$b){Hex ([Security.Cryptography.SHA256]::HashData($b))}
function Part([byte[]]$b,[int]$p,[int]$n){Need ($p-ge 0-and $n-ge 0-and $p+$n-le $b.Length) '读取越界'; $r=[byte[]]::new($n);[Array]::Copy($b,$p,$r,0,$n);return ,$r}
function U16([byte[]]$b,[int]$p){Need ($p-ge 0-and $p+2-le $b.Length) 'u16越界';[BitConverter]::ToUInt16($b,$p)}
function U32([byte[]]$b,[int]$p){Need ($p-ge 0-and $p+4-le $b.Length) 'u32越界';[BitConverter]::ToUInt32($b,$p)}
# IEEE CRC32，仅完整明文字节循环；密码算法本体均调用平台。
$script:crcTable=[uint32[]]::new(256)
for($i=0;$i-lt 256;$i++){$c=[uint32]$i;for($j=0;$j-lt 8;$j++){if($c-band 1){$c=($c-shr 1)-bxor [uint32]3988292384}else{$c=$c-shr 1}};$script:crcTable[$i]=$c}
function Crc([byte[]]$b){$c=[uint32]::MaxValue;foreach($v in $b){$c=($c-shr 8)-bxor $script:crcTable[($c-bxor $v)-band 255]};'{0:x8}'-f ($c-bxor [uint32]::MaxValue)}
function AesBlock([byte[]]$key,[byte[]]$block){$a=[Security.Cryptography.Aes]::Create();try{$a.Mode='ECB';$a.Padding='None';$a.Key=$key;$t=$a.CreateEncryptor();try{return ,$t.TransformFinalBlock($block,0,$block.Length)}finally{$t.Dispose()}}finally{$a.Dispose()}}
function Kat {
 $script:stage='KAT'
 Need ((Hex (AesBlock ([Convert]::FromHexString('000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f')) ([Convert]::FromHexString('00112233445566778899aabbccddeeff'))))-eq '8ea2b7ca516745bfeafc49904b496089') 'AES256标准向量'
 $p=[Security.Cryptography.Rfc2898DeriveBytes]::Pbkdf2([Text.Encoding]::ASCII.GetBytes('password'),[Text.Encoding]::ASCII.GetBytes('salt'),1,[Security.Cryptography.HashAlgorithmName]::SHA1,20)
 Need ((Hex $p)-eq '0c60c80f961f0e71f3a9b524af6012062fe037a6') 'PBKDF2 RFC6070'
 $h=[Security.Cryptography.HMACSHA1]::new([byte[]](1..20|ForEach-Object{0x0b}));try{Need ((Hex ($h.ComputeHash([Text.Encoding]::ASCII.GetBytes('Hi There'))))-eq 'b617318655057264e28bc0b6fb378c8ef146be00') 'HMAC RFC2202'}finally{$h.Dispose()}
 Need ((Crc ([Text.Encoding]::ASCII.GetBytes('123456789')))-eq 'cbf43926') 'CRC非空向量';Need ((Crc ([byte[]]::new(0)))-eq '00000000') 'CRC空向量'
 @{status='PASS_PRIMITIVE_KAT_ONLY';AES256=$true;PBKDF2_SHA1=$true;HMAC_SHA1=$true;CRC32=$true}
}
function Save($value){Need (-not [IO.File]::Exists($Report)) '报告已存在';$bytes=[Text.UTF8Encoding]::new($false).GetBytes(($value|ConvertTo-Json -Depth 18));$s=[IO.File]::Open($Report,[IO.FileMode]::CreateNew);try{$s.Write($bytes)}finally{$s.Dispose()}}
# 从各盘实际长度计算坐标，绝不以固定65536乘盘号。
function Position([int]$disk,[long]$offset){Need ($disk-ge 0-and $disk-lt $script:disks.Count) '盘号越界';Need ($offset-ge 0-and $offset-lt $script:disks[$disk].Length) '盘内offset越界';return $script:starts[$disk]+$offset}
function DiskAt([long]$p){for($d=$script:disks.Count-1;$d-ge 0;$d--){if($p-ge $script:starts[$d]){return $d}};throw '位置无所属盘'}
function HeaderRange([long]$p,[int]$n){$d=DiskAt $p;Need ($p+$n-le $script:starts[$d]+$script:disks[$d].Length) '头记录跨盘';return $d}
function Extra([byte[]]$x){Need ((Hex $x)-eq '0199070002004145030000') 'AES extra不属于AE2/AES256/STORE固定profile'}
function Verify {
 $script:stage='前置明文'
 Need ($Volumes.Count-eq 1-or $Volumes.Count-eq 3) '仅允许单卷或三卷'
 $names=@('中文.txt','empty.bin','binary.bin');$hashes=@('0dcbe6ba6896e2037291011a9c040083942f1ccc733f5431712014238264b0a4','e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855','ac4bbaf8590c9de84b2be78bd0f467b7594d0a90d9302df0d8e935af15ca70ea')
 $expected=@([Text.Encoding]::UTF8.GetBytes("多卷中文密码夹具`n"),[byte[]]::new(0),[byte[]]::new(163840));for($i=0;$i-lt 163840;$i++){$expected[2][$i]=[byte]($i%251)}
 $oracleRows=Get-Content -LiteralPath $Oracle -Raw -Encoding utf8|ConvertFrom-Json
 Need ($oracleRows.Count-eq 3) 'oracle项目数'
 for($i=0;$i-lt 3;$i++){$plain=[IO.File]::ReadAllBytes((Join-Path $PlainRoot $names[$i]));Need ((Hex $plain)-ceq (Hex $expected[$i])) '原明文与固定配方不符';Need ((Hash $plain)-eq $hashes[$i]) '固定明文SHA';$row=$oracleRows[$i];Need ($row.relativePath-ceq $names[$i]-and $row.bytes-eq $plain.Length-and $row.sha256-eq $hashes[$i]-and $row.crc32-eq (Crc $plain)) 'JDK前置oracle不符'}
 $script:stage='卷拓扑'
 $script:disks=@();$script:starts=@();$total=0;$inputIdentity=@()
 foreach($v in $Volumes){Need ([IO.File]::Exists($v)) "缺卷 $v";Need (-not ((Get-Item -LiteralPath $v).Attributes-band [IO.FileAttributes]::ReparsePoint)) '拒绝链接卷';$b=[IO.File]::ReadAllBytes($v);Need ($b.Length-gt 0-and $b.Length-lt 1048576) '卷大小';$script:disks+=,$b;$script:starts+=,$total;$total+=$b.Length;$inputIdentity+=@{path=[IO.Path]::GetFullPath($v);bytes=$b.Length;sha256=Hash $b}}
 Need ($total-lt 1048576) '归档总大小上界';$script:all=[byte[]]::new($total);for($d=0;$d-lt $script:disks.Count;$d++){[Array]::Copy($script:disks[$d],0,$script:all,$script:starts[$d],$script:disks[$d].Length)}
 $last=$script:disks[-1];$e=$last.Length-22;Need ($e-ge 0-and (U32 $last $e)-eq 0x06054b50-and (U16 $last ($e+20))-eq 0) '唯一EOF EOCD前提';$match=0;for($i=0;$i-le $last.Length-22;$i++){if((U32 $last $i)-eq 0x06054b50-and $i+22+(U16 $last ($i+20))-eq $last.Length){$match++}};Need ($match-eq 1) 'EOCD不唯一'
 $endDisk=U16 $last ($e+4);$cdDisk=U16 $last ($e+6);$onDisk=U16 $last ($e+8);$count=U16 $last ($e+10);$cdSize=U32 $last ($e+12);$cdOffset=U32 $last ($e+16)
 Need ($endDisk-eq $script:disks.Count-1-and $cdDisk-eq $endDisk-and $count-eq 3-and $cdSize-eq 200) 'EOCD盘号/总数/目录长度'
 if($Volumes.Count-eq 3){Need ($script:disks[0].Length-eq 65512-and $script:disks[1].Length-eq 65536-and $last.Length-eq 33279-and $e-eq 33257-and $cdOffset-eq 33057) '三卷固定尺寸/offset';Need ((U32 $script:disks[0] 0)-eq 0x08074b50) '首盘marker'}
 $cdStart=Position $cdDisk $cdOffset;$cdEnd=$cdStart+$cdSize;Need ($cdEnd-eq $script:starts[-1]+$e) 'CD终点不紧接EOCD'
 $script:stage='中央目录'
 $entries=@();$p=$cdStart;$perDisk=[int[]]::new($script:disks.Count)
 for($i=0;$i-lt 3;$i++){
  Need ($p+46-le $cdEnd-and (U32 $script:all $p)-eq 0x02014b50) 'CD签名/边界';$nl=U16 $script:all ($p+28);$xl=U16 $script:all ($p+30);$cl=U16 $script:all ($p+32);$length=46+$nl+$xl+$cl;$d=HeaderRange $p $length;$perDisk[$d]++
  Need ($p+$length-le $cdEnd-and $cl-eq 0-and $xl-eq 11) 'CD长度/comment';$nb=Part $script:all ($p+46) $nl;$name=[Text.UTF8Encoding]::new($false,$true).GetString($nb)
  Need ($name-ceq $names[$i]-and (Hex $nb)-eq (Hex ([Text.Encoding]::UTF8.GetBytes($names[$i])))) 'CD名称全集/顺序/原UTF8bytes'
  Need ((U16 $script:all ($p+6))-eq 51-and (U16 $script:all ($p+8))-eq 0x0801-and (U16 $script:all ($p+10))-eq 99-and (U32 $script:all ($p+16))-eq 0) 'CD flags/method/AE2 CRC/version'
  Need ((U16 $script:all ($p+36))-eq 0-and (U32 $script:all ($p+38))-eq 0x20) '目录/链接/属性不符';Extra (Part $script:all ($p+46+$nl) $xl)
  $packed=U32 $script:all ($p+20);$size=U32 $script:all ($p+24);Need ($size-eq $expected[$i].Length-and $packed-eq $size+28) 'STORE大小/开销'
  $ld=U16 $script:all ($p+34);$lo=U32 $script:all ($p+42);$lp=Position $ld $lo
  $entries+=@{name=$name;index=$i;cdPosition=$p;cdDisk=$d;localDisk=$ld;localOffset=$lo;localPosition=$lp;packed=$packed;size=$size;nameHex=Hex $nb;timeHex=Hex (Part $script:all ($p+12) 4)};$p+=$length
 }
 Need ($p-eq $cdEnd-and $onDisk-eq $perDisk[$endDisk]) 'EOCD本盘目录条数与实际CD记录矛盾'
 $script:stage='本地目录';$next=if($Volumes.Count-eq 3){4}else{0}
 foreach($entry in $entries){$p=$entry.localPosition;Need ($p-eq $next-and (U32 $script:all $p)-eq 0x04034b50) 'local offset/覆盖/漏字节/签名';$nl=U16 $script:all ($p+26);$xl=U16 $script:all ($p+28);$null=HeaderRange $p (30+$nl+$xl)
  Need ((U16 $script:all ($p+4))-eq 51-and (U16 $script:all ($p+6))-eq 0x0801-and (U16 $script:all ($p+8))-eq 99-and (U32 $script:all ($p+14))-eq 0) 'local flags/method/CRC/version'
  Need ((Hex (Part $script:all ($p+10) 4))-eq $entry.timeHex-and (U32 $script:all ($p+18))-eq $entry.packed-and (U32 $script:all ($p+22))-eq $entry.size-and (Hex (Part $script:all ($p+30) $nl))-eq $entry.nameHex) 'local与CD元数据不一致';Extra (Part $script:all ($p+30+$nl) $xl)
  $entry.dataPosition=$p+30+$nl+$xl;$next=$entry.dataPosition+$entry.packed;Need ($next-le $cdStart) '数据越入CD'
 };Need ($next-eq $cdStart) '数据不紧接CD'
 $results=@()
 foreach($entry in $entries){$script:stage="认证:$($entry.name)";$p=$entry.dataPosition;$salt=Part $script:all $p 16;$verifier=Part $script:all ($p+16) 2;$cipher=Part $script:all ($p+18) $entry.size;$tag=Part $script:all ($p+18+$entry.size) 10
  $key=[Security.Cryptography.Rfc2898DeriveBytes]::Pbkdf2([Text.Encoding]::UTF8.GetBytes($Password),$salt,1000,[Security.Cryptography.HashAlgorithmName]::SHA1,66);Need ((Hex $verifier)-eq (Hex (Part $key 64 2))) 'password verifier错误'
  $h=[Security.Cryptography.HMACSHA1]::new((Part $key 32 32));try{$mac=$h.ComputeHash($cipher)}finally{$h.Dispose()};Need ([Security.Cryptography.CryptographicOperations]::FixedTimeEquals($tag,(Part $mac 0 10))) '完整密文HMAC错误'
  $script:stage="明文:$($entry.name)";$a=[Security.Cryptography.Aes]::Create();$plain=[byte[]]::new($cipher.Length)
  try{$a.Mode='ECB';$a.Padding='None';$a.Key=Part $key 0 32;$t=$a.CreateEncryptor();try{for($offset=0;$offset-lt $cipher.Length;$offset+=16){$nonce=[byte[]]::new(16);[Array]::Copy([BitConverter]::GetBytes([uint32](1+$offset/16)),0,$nonce,0,4);$stream=[byte[]]::new(16);$n=$t.TransformBlock($nonce,0,16,$stream,0);Need ($n-eq 16) 'AES计数块长度';for($j=0;$j-lt [Math]::Min(16,$cipher.Length-$offset);$j++){$plain[$offset+$j]=$cipher[$offset+$j]-bxor $stream[$j]}}}finally{$t.Dispose()}}finally{$a.Dispose()}
  $i=$entry.index;Need ((Hex $plain)-ceq (Hex $expected[$i])) '完整plaintext字节不符';Need ((Hash $plain)-eq $hashes[$i]-and (Crc $plain)-eq $oracleRows[$i].crc32) '明文SHA/独立CRC/JDK交叉不符'
  $ranges=@();$remain=$entry.packed;$pos=$entry.dataPosition;while($remain-gt 0){$d=DiskAt $pos;$off=$pos-$script:starts[$d];$take=[Math]::Min($remain,$script:disks[$d].Length-$off);$ranges+=@{disk=$d;offset=$off;bytes=$take};$pos+=$take;$remain-=$take}
  $results+=@{name=$entry.name;bytes=$plain.Length;sha256=Hash $plain;crc32=Crc $plain;AE2ZipCrc=0;flags='0801';method=99;AES='AE2/AES256/STORE';saltHex=Hex $salt;verifierMatched=$true;fullCipherHmacMatched=$true;allPlaintextBytesMatched=$true;dataRanges=$ranges;localDisk=$entry.localDisk;localOffset=$entry.localOffset;centralDisk=$entry.cdDisk}
 }
 $script:stage='原件保护';for($d=0;$d-lt $Volumes.Count;$d++){Need ((Hash ([IO.File]::ReadAllBytes($Volumes[$d])))-eq $inputIdentity[$d].sha256) '输入在校验中变化'}
 @{status='PASS_FIXED_PROFILE_REFERENCE_ONLY_NOT_PRODUCT';volumes=$inputIdentity;directorySet=@();files=$results;EOCD=@{disk=$endDisk;cdStartDisk=$cdDisk;onDisk=$onDisk;totalEntries=$count;actualCdCounts=$perDisk;cdOffset=$cdOffset;cdSize=$cdSize};passwordUtf8Hex=Hex ([Text.Encoding]::UTF8.GetBytes($Password));inputUnchanged=$true;limits='仅两组三普通文件固定profile；不证明目录跨盘/一般ZIP互操作/原三卷/产品'}
}
try {if($Action-eq 'Kat'){$result=Kat}else{$result=Verify};Save $result;Write-Output $result.status;exit 0}
catch{$errorRecord=$_;if($Report-and -not [IO.File]::Exists($Report)){Save @{status='REJECTED_FIRST_ERROR';stage=$script:stage;message=$errorRecord.Exception.Message;trace=$errorRecord.ScriptStackTrace;fullError=$errorRecord.ToString()}};[Console]::Error.WriteLine($errorRecord.ToString());exit 1}