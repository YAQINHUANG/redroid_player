import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;
import java.security.MessageDigest;
import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.*;
class PrepareZipReference {
 static final String[] N={"中文.txt","empty.bin","binary.bin"};
 static final String[] H={"0dcbe6ba6896e2037291011a9c040083942f1ccc733f5431712014238264b0a4","e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855","ac4bbaf8590c9de84b2be78bd0f467b7594d0a90d9302df0d8e935af15ca70ea"};
 static void need(boolean x,String m){if(!x)throw new IllegalStateException(m);}
 static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static int u16(byte[]b,int p){return (b[p]&255)|((b[p+1]&255)<<8);}
 static long u32(byte[]b,int p){return Integer.toUnsignedLong((b[p]&255)|((b[p+1]&255)<<8)|((b[p+2]&255)<<16)|((b[p+3]&255)<<24));}
 static byte[][] payload(Path p)throws Exception {
  byte[][] b={"多卷中文密码夹具\n".getBytes(StandardCharsets.UTF_8),new byte[0],new byte[163840]};
  for(int i=0;i<b[2].length;i++)b[2][i]=(byte)(i%251);
  for(int i=0;i<3;i++){need(Arrays.equals(b[i],Files.readAllBytes(p.resolve(N[i]))),"明文完整字节不符 "+N[i]);need(hash(b[i]).equals(H[i]),"明文来源SHA不符");}
  return b;
 }
 static ZipFile zip(Path p){ZipFile z=new ZipFile(p.toFile(),"测试密码甲".toCharArray());z.setCharset(StandardCharsets.UTF_8);z.setUseUtf8CharsetForPasswords(true);return z;}
 public static void main(String[]a)throws Exception {
  String mode=a[0];Path input=Path.of(a[1]).toAbsolutePath();
  if(mode.equals("preflight")){
   byte[][] b=payload(input);System.out.print("[");for(int i=0;i<3;i++){CRC32 c=new CRC32();c.update(b[i]);if(i>0)System.out.print(",");System.out.printf("{\"relativePath\":\"%s\",\"bytes\":%d,\"sha256\":\"%s\",\"crc32\":\"%08x\"}",N[i],b[i].length,hash(b[i]),c.getValue());}System.out.println("]");
  }else if(mode.equals("createSingle")){
   Path out=Path.of(a[2]).toAbsolutePath();payload(input);need(!Files.exists(out),"输出已存在");Files.createDirectories(out.getParent());
   ZipParameters p=new ZipParameters();p.setCompressionMethod(CompressionMethod.STORE);p.setEncryptFiles(true);p.setEncryptionMethod(EncryptionMethod.AES);p.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);p.setAesVersion(AesVersion.TWO);
   List<java.io.File> files=new ArrayList<>();for(String n:N)files.add(input.resolve(n).toFile());zip(out).addFiles(files,p);System.out.println("单卷生成完成 "+hash(Files.readAllBytes(out)));
  }else if(mode.equals("deriveFixedSplit")){
   String[] names={"native.z01","native.z02","native.zip"};int[] sizes={65512,65536,33279};String[] hashes={"7c4bd9bcbcccbe5a57cbe44abc88499d3581b03e5a1cf7b054e9b64c5f29feb5","01a5412a81a9b0a12dac92916bd934ab1e4ae17c971acb81ff297fa3ddcb973b","675e79bbef87503c57d294069e1215125ef6f64be9233d9d472d84cc8f45020c"};
   byte[][] originals=new byte[3][];for(int i=0;i<3;i++){originals[i]=Files.readAllBytes(input.resolve(names[i]));need(originals[i].length==sizes[i]&&hash(originals[i]).equals(hashes[i]),"原卷身份不符");}
   byte[] b=originals[2].clone();int e=b.length-22;need(e==33257&&u32(b,e)==0x06054b50L&&u16(b,e+20)==0,"EOCD位置不符");
   int matches=0;for(int q=0;q<=b.length-22;q++)if(u32(b,q)==0x06054b50L&&q+22+u16(b,q+20)==b.length)matches++;need(matches==1,"EOCD不唯一");
   need(u16(b,e+4)==2&&u16(b,e+6)==2&&u16(b,e+8)==0&&u16(b,e+10)==3&&u32(b,e+12)==200&&u32(b,e+16)==33057,"EOCD前置不符");
   int q=33057,count=0;while(q<e){need(q+46<=e&&u32(b,q)==0x02014b50L,"CD结构不符");q+=46+u16(b,q+28)+u16(b,q+30)+u16(b,q+32);count++;}need(q==e&&count==3,"CD边界计数不符");
   b[e+8]=3;need(b[e+9]==0,"字段高位不符");Path out=Path.of(a[2]).toAbsolutePath();need(!Files.exists(out),"派生目录已存在");Files.createDirectories(out);
   for(int i=0;i<3;i++){byte[] next=i==2?b:originals[i];Files.write(out.resolve(names[i]),next,StandardOpenOption.CREATE_NEW);int diff=0;for(int k=0;k<next.length;k++)if(next[k]!=originals[i][k]){need(i==2&&k==33265,"出现额外差异");diff++;}need(diff==(i==2?1:0),"差异数不符");need(Arrays.equals(originals[i],Files.readAllBytes(input.resolve(names[i]))),"原卷发生变化");System.out.println(names[i]+" bytes="+next.length+" sha256="+hash(next)+" changedBytes="+diff);}
  }else if(mode.equals("extract")){
   Path out=Path.of(a[2]).toAbsolutePath(),plain=Path.of(a[3]).toAbsolutePath();byte[][] expected=payload(plain);need(!Files.exists(out),"回读输出已存在");Files.createDirectories(out);zip(input).extractAll(out.toString());
   try(var walk=Files.walk(out)){List<Path> all=walk.filter(p->!p.equals(out)).toList();need(all.size()==3,"目录或文件全集不符");for(Path f:all)need(Files.isRegularFile(f)&&!Files.isSymbolicLink(f),"非普通文件");}
   for(int i=0;i<3;i++)need(Arrays.equals(expected[i],Files.readAllBytes(out.resolve(N[i]))),"回读完整字节不符 "+N[i]);System.out.println("同jar真实extractAll及三文件全字节PASS，非独立oracle或产品PASS");
  }else throw new IllegalArgumentException("未知操作");
 }
}