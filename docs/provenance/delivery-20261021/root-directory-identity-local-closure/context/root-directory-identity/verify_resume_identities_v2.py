import collections
import hashlib
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET
base=Path('/mnt/e/Qin/ai/redroid_player')
archive=base/'tmp/data/delivery-20261021/root-directory-identity'
run=archive/sys.argv[1]
result=json.loads((run/'result.json').read_text())
assert result['exitCode']==0
assert all(result['counts'][k]==0 for k in ['failures','errors','skipped'])
identities=json.loads((run/'test-identities.json').read_text())
counts=collections.Counter(tuple(x) for x in identities)
assert all(n==1 for n in counts.values()), 'duplicate method identity'
expected=[]
for cls,folder,number in [('SmbRepositoryTest','smb',30),('FileBrowserCompressionSubmissionTest','browser',15)]:
    path=base/f'github/mpv-android/app/src/test/java/is/xyz/mpv/{folder}/{cls}.kt'
    methods=re.findall(r'@Test\s+fun `([^`]+)`',path.read_text())
    assert len(methods)==number,(cls,len(methods))
    expected.extend((f'is.xyz.mpv.{folder}.{cls}',f'is.xyz.mpv.{folder}.{cls}',name) for name in methods)
    actual=[x for x in counts if x[0]==f'is.xyz.mpv.{folder}.{cls}']
    assert collections.Counter(actual)==collections.Counter(x for x in expected if x[0]==f'is.xyz.mpv.{folder}.{cls}')
assert all(counts[x]==1 for x in expected)
summary={'run':sys.argv[1],'tests':len(identities),'suites':len({x[0] for x in identities}),'targetedMethods':45,'targetedIdentityExact':True,'allCountsClean':True,'originalTwoMethodIdentitiesPresent':True}
assert counts[('is.xyz.mpv.smb.SmbRepositoryTest','is.xyz.mpv.smb.SmbRepositoryTest','合法配置根空名目录必须保留原始身份')]==1
assert counts[('is.xyz.mpv.browser.FileBrowserCompressionSubmissionTest','is.xyz.mpv.browser.FileBrowserCompressionSubmissionTest','真实Repository合法根与非根身份均应成功')]==1
if sys.argv[1]=='full-01':
    old=json.loads((base/'tmp/data/delivery-20261021/s3-compression/amendment-full-01/test-identities.json').read_text())
    prior=collections.Counter(tuple(x) for x in old)
    removed=list((prior-counts).elements())
    added=list((counts-prior).elements())
    cls='is.xyz.mpv.browser.FileBrowserCompressionSubmissionTest'
    assert removed==[(cls,cls,'真实Repository记录空名根目录拒绝并接纳非根隔离身份夹具')],removed
    assert (cls,cls,'真实Repository合法根与非根身份均应成功') in added
    new=[x for x in added if x!=(cls,cls,'真实Repository合法根与非根身份均应成功')]
    assert len(new)==11,new
    assert all(x in expected for x in new)
    assert len(identities)==1184 and summary['suites']==173
    summary.update({'baselineTests':len(old),'newMethods':new,'renamedOldMethod':removed,'renamedNewMethod':(cls,cls,'真实Repository合法根与非根身份均应成功'),'fullMultisetMatchesOldPlus11AndRename':True})
with (run/'identity-validation.json').open('x') as f: json.dump(summary,f,ensure_ascii=False,indent=2)
print(json.dumps(summary,ensure_ascii=False))