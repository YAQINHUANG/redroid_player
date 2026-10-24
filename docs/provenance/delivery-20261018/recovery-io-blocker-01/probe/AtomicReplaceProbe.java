import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;

public class AtomicReplaceProbe {
    private static final int LIMIT = 1000;
    private static final long BUDGET_NANOS = 30_000_000_000L;
    private static long started;

    private static boolean expired(String operation, int iteration, int completed) {
        if (System.nanoTime() - started < BUDGET_NANOS) return false;
        System.out.println("STATUS=DEADLINE_BEFORE_NEXT_OPERATION");
        System.out.println("OPERATION=" + operation);
        System.out.println("ITERATION=" + iteration);
        System.out.println("COMPLETED=" + completed);
        return true;
    }

    private static String field(String value, Path root) {
        if (value == null) return "null";
        String normalized = value.replace(root.toString(), "<probe-root>").replace(root.toString().replace('\\', '/'), "<probe-root>");
        return normalized.replace("\r", "\\r").replace("\n", "\\n");
    }

    private static String fileField(String value, Path root) {
        if (value == null) return "null";
        try {
            Path path = Path.of(value).toAbsolutePath().normalize();
            if (path.startsWith(root) && !path.equals(root)) return root.relativize(path).toString();
        } catch (Exception invalid) {
            return "<unresolved-path-redacted>";
        }
        return "<outside-probe-redacted>";
    }

    private static void attributes(String label, Path path) {
        try {
            BasicFileAttributes basic = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            System.out.println(label + "_BASIC=size:" + basic.size() + ",regular:" + basic.isRegularFile()
                + ",directory:" + basic.isDirectory() + ",symlink:" + basic.isSymbolicLink()
                + ",modified:" + basic.lastModifiedTime());
        } catch (Exception diagnostic) {
            System.out.println(label + "_BASIC_ERROR=" + diagnostic.getClass().getName());
        }
        try {
            DosFileAttributes dos = Files.readAttributes(path, DosFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            System.out.println(label + "_DOS=readonly:" + dos.isReadOnly() + ",hidden:" + dos.isHidden()
                + ",system:" + dos.isSystem() + ",archive:" + dos.isArchive());
        } catch (Exception diagnostic) {
            System.out.println(label + "_DOS_ERROR=" + diagnostic.getClass().getName());
        }
    }

    public static void main(String[] args) throws Exception {
        Path expected = Path.of("<probe-root>").toAbsolutePath().normalize();
        Path root = Path.of(args[0]).toAbsolutePath().normalize();
        if (!root.equals(expected) || Files.isSymbolicLink(root) || !root.toRealPath().equals(root)) {
            throw new IllegalArgumentException("Probe root is outside the exclusively created directory");
        }
        Path data = root.resolve("data").normalize();
        if (!data.startsWith(root) || data.equals(root) || Files.exists(data, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Probe data directory already exists or escapes root");
        }
        Files.createDirectory(data);
        Path temporary = data.resolve(".recovery-registry.tmp").normalize();
        Path target = data.resolve("recovery-registry.bin").normalize();
        if (!temporary.startsWith(data) || !target.startsWith(data) || temporary.equals(data) || target.equals(data)
            || Files.exists(temporary, LinkOption.NOFOLLOW_LINKS) || Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Probe file boundary or freshness check failed");
        }
        System.out.println("PROBE_PID=" + ProcessHandle.current().pid());
        System.out.println("LIMIT=" + LIMIT);
        System.out.println("BUDGET_SECONDS=30");
        int iteration = 0;
        int completed = 0;
        String operation = "NONE";
        started = System.nanoTime();
        try {
            for (iteration = 1; iteration <= LIMIT; iteration++) {
                byte[] content = new byte[1123];
                for (int index = 0; index < content.length; index++) content[index] = (byte) ((index + iteration) % 251);
                ByteBuffer.wrap(content).putInt(iteration);
                operation = "Files.write";
                if (expired(operation, iteration, completed)) return;
                Files.write(temporary, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                operation = "FileChannel.open";
                if (expired(operation, iteration, completed)) return;
                try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                    operation = "FileChannel.force";
                    if (expired(operation, iteration, completed)) return;
                    channel.force(true);
                }
                operation = "Files.move(ATOMIC_MOVE,REPLACE_EXISTING)";
                if (expired(operation, iteration, completed)) return;
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                completed++;
            }
            System.out.println("STATUS=ONE_ROUND_COMPLETED_WITHOUT_EXCEPTION");
            System.out.println("COMPLETED=" + completed);
            System.out.println("ELAPSED_MILLIS=" + ((System.nanoTime() - started) / 1_000_000L));
        } catch (Exception first) {
            System.out.println("STATUS=FIRST_EXCEPTION_STOPPED");
            System.out.println("EXCEPTION_CLASS=" + first.getClass().getName());
            System.out.println("ITERATION=" + iteration);
            System.out.println("COMPLETED=" + completed);
            System.out.println("OPERATION=" + operation);
            System.out.println("THREAD_INTERRUPTED=" + Thread.currentThread().isInterrupted());
            if (first instanceof FileSystemException filesystem) {
                System.out.println("GET_FILE=" + fileField(filesystem.getFile(), root));
                System.out.println("GET_OTHER_FILE=" + fileField(filesystem.getOtherFile(), root));
                System.out.println("GET_REASON=" + field(filesystem.getReason(), root));
            }
            StringWriter trace = new StringWriter();
            first.printStackTrace(new PrintWriter(trace));
            System.out.println("FIRST_TRACE_BEGIN");
            System.out.println(field(trace.toString(), root));
            System.out.println("FIRST_TRACE_END");
            attributes("TEMPORARY", temporary);
            attributes("TARGET", target);
            System.exit(2);
        }
        attributes("TEMPORARY", temporary);
        attributes("TARGET", target);
    }
}
