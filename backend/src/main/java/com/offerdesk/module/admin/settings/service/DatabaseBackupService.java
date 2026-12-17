package com.offerdesk.module.admin.settings.service;

import com.offerdesk.common.backup.BackupOffsiteStore;
import com.offerdesk.common.security.BackupCipher;
import com.offerdesk.common.settings.service.SystemSettingsService;
import com.offerdesk.common.util.AdminTime;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 数据库逻辑备份：调用 mysqldump 生成 gzip SQL，并按 backupDays 清理。
 *
 * <p>不把数据库口令拼进命令行参数，而是通过进程环境变量 MYSQL_PWD 传入，
 * 避免出现在进程列表/日志里。备份失败只影响备份任务，不影响业务请求。
 */
@Service
public class DatabaseBackupService {

    private static final Logger log = LoggerFactory.getLogger(DatabaseBackupService.class);
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final String PREFIX = "offerdesk-";
    private static final String SUFFIX_PLAIN = ".sql.gz";
    private static final String SUFFIX_ENCRYPTED = ".sql.gz.enc";

    private final SystemSettingsService systemSettingsService;
    private final String jdbcUrl;
    private final String dbUser;
    private final String dbPassword;
    private final String backupUser;
    private final String backupPassword;
    private final String dumpCommand;
    private final Path backupDir;
    private final int timeoutSeconds;
    private final boolean disableSsl;
    private final BackupCipher backupCipher;
    private final BackupOffsiteStore offsiteStore;

    public DatabaseBackupService(SystemSettingsService systemSettingsService,
            @Value("${spring.datasource.url}") String jdbcUrl,
            @Value("${spring.datasource.username}") String dbUser,
            @Value("${spring.datasource.password:}") String dbPassword,
            @Value("${offerdesk.backup.username:}") String backupUser,
            @Value("${offerdesk.backup.password:}") String backupPassword,
            @Value("${offerdesk.backup.dump-command:mysqldump}") String dumpCommand,
            @Value("${offerdesk.backup.dir:./data/backups}") String backupDir,
            @Value("${offerdesk.backup.timeout-seconds:600}") int timeoutSeconds,
            @Value("${offerdesk.backup.disable-ssl:true}") boolean disableSsl,
            @Value("${offerdesk.backup.encryption-enabled:true}") boolean encryptionEnabled,
            @Value("${offerdesk.backup.encryption-key:}") String encryptionKey,
            @Value("${offerdesk.admin.jwt.secret:}") String adminJwtSecret,
            BackupOffsiteStore backupOffsiteStore) {
        this.systemSettingsService = systemSettingsService;
        this.jdbcUrl = jdbcUrl;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
        this.backupUser = backupUser == null || backupUser.isBlank() ? dbUser : backupUser;
        this.backupPassword = backupPassword == null || backupPassword.isBlank()
                ? dbPassword : backupPassword;
        this.dumpCommand = dumpCommand;
        this.backupDir = Path.of(backupDir);
        this.timeoutSeconds = Math.max(30, timeoutSeconds);
        this.disableSsl = disableSsl;
        String material = encryptionKey == null || encryptionKey.isBlank() ? adminJwtSecret : encryptionKey;
        this.backupCipher = encryptionEnabled ? new BackupCipher(material) : null;
        this.offsiteStore = backupOffsiteStore == null
                ? BackupOffsiteStore.disabled() : backupOffsiteStore;
        if (this.backupCipher == null && this.offsiteStore.enabled()) {
            throw new IllegalStateException(
                    "启用异地备份时必须开启 DB_BACKUP_ENCRYPTION_ENABLED=true，避免明文备份上传到 OSS");
        }
    }

    public boolean offsiteEnabled() {
        return offsiteStore.enabled();
    }

    public synchronized BackupResult backupNow(String trigger) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String suffix = backupCipher == null ? SUFFIX_PLAIN : SUFFIX_ENCRYPTED;
        String fileName = PREFIX + FILE_TIME.format(now) + suffix;
        Path target = backupDir.resolve(fileName);
        Path temp = null;
        try {
            Files.createDirectories(backupDir);
            temp = Files.createTempFile("offerdesk-backup-", ".sql");
            DatabaseSpec spec = parseJdbcUrl(jdbcUrl);
            List<String> command = new ArrayList<>();
            command.add(dumpCommand);
            command.add("--host=" + spec.host());
            command.add("--port=" + spec.port());
            command.add("--user=" + backupUser);
            command.add("--single-transaction");
            command.add("--quick");
            command.add("--routines");
            command.add("--events");
            command.add("--triggers");
            command.add("--no-tablespaces");
            String lowerCommand = dumpCommand.toLowerCase(java.util.Locale.ROOT);
            if (disableSsl) {
                // Docker/内网 MySQL 常用自签证书；需要 TLS 的环境可设 DB_BACKUP_DISABLE_SSL=false
                command.add(lowerCommand.contains("mariadb") ? "--skip-ssl" : "--ssl-mode=DISABLED");
            }
            // mysqldump 支持 --set-gtid-purged；MariaDB dump 不支持，历史镜像曾用后者。
            if (lowerCommand.contains("mysqldump")) {
                command.add("--set-gtid-purged=OFF");
            }
            command.add("--default-character-set=utf8mb4");
            command.add(spec.database());

            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectErrorStream(true);
            builder.redirectOutput(temp.toFile());
            if (backupPassword != null && !backupPassword.isEmpty()) {
                builder.environment().put("MYSQL_PWD", backupPassword);
            }
            Process process = builder.start();
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IllegalStateException("备份命令超时（" + timeoutSeconds + " 秒）");
            }
            if (process.exitValue() != 0) {
                String detail = readPrefix(temp, 500);
                throw new IllegalStateException("备份命令退出码 " + process.exitValue()
                        + (detail.isBlank() ? "" : "：" + detail));
            }

            writeBackup(temp, target, backupCipher);
        } catch (Exception ex) {
            // 本地备份尚未生成（或写入失败）时才删除目标文件。
            deleteQuietly(target);
            log.error("database backup failed, trigger={}: {}", trigger, ex.getMessage());
            throw new IllegalStateException("数据库备份失败：" + ex.getMessage(), ex);
        } finally {
            if (temp != null) {
                deleteQuietly(temp);
            }
        }

        long size;
        try {
            size = Files.size(target);
        } catch (IOException ex) {
            deleteQuietly(target);
            log.error("database backup stat failed, file={}: {}", fileName, ex.getMessage());
            throw new IllegalStateException("数据库备份失败：无法读取备份文件大小", ex);
        }

        boolean offsiteUploaded = false;
        if (offsiteStore.enabled()) {
            try {
                offsiteStore.upload(target, fileName);
                offsiteUploaded = true;
                log.info("database backup uploaded offsite: file={}, size={}, trigger={}",
                        fileName, size, trigger);
            } catch (Exception ex) {
                // 本地备份保留，不因为异地上传失败而删除；通过异常让手动备份/定时任务显式报错。
                log.error("offsite backup upload failed; local backup kept: file={}, error={}",
                        fileName, ex.getMessage());
                throw new IllegalStateException("本地备份已生成（" + fileName
                        + "），但异地备份上传失败：" + ex.getMessage(), ex);
            }
        }
        try {
            cleanupExpired();
        } catch (Exception ex) {
            log.warn("cleanup database backups failed: {}", ex.getMessage());
        }
        log.info("database backup done: file={}, size={}, trigger={}, offsite={}",
                fileName, size, trigger, offsiteUploaded);
        return new BackupResult(fileName, size, AdminTime.toOffset(now), offsiteUploaded);
    }

    /**
     * 备份统一先 gzip 再（可选）AES-GCM 加密，保证 {@code .sql.gz.enc} 名副其实。
     * 2026-11-27 之前已有的加密备份是未压缩 SQL，解密后直接导入即可，不需要 gunzip。
     */
    static void writeBackup(Path rawInput, Path target, BackupCipher backupCipher) throws IOException {
        if (backupCipher == null) {
            try (InputStream input = Files.newInputStream(rawInput);
                    OutputStream output = Files.newOutputStream(target);
                    GZIPOutputStream gzip = new GZIPOutputStream(output)) {
                input.transferTo(gzip);
            }
            return;
        }
        // BackupCipher 的 nonce 必须是文件开头，不能被 gzip 压缩；先压缩到临时文件再加密。
        Path compressed = Files.createTempFile("offerdesk-backup-", ".sql.gz");
        try {
            try (InputStream input = Files.newInputStream(rawInput);
                    OutputStream output = Files.newOutputStream(compressed);
                    GZIPOutputStream gzip = new GZIPOutputStream(output)) {
                input.transferTo(gzip);
            }
            try (InputStream input = Files.newInputStream(compressed);
                    OutputStream output = Files.newOutputStream(target)) {
                backupCipher.encrypt(input, output);
            }
        } finally {
            Files.deleteIfExists(compressed);
        }
    }

    public List<BackupFile> list() {
        if (!Files.isDirectory(backupDir)) {
            return List.of();
        }
        try (var stream = Files.list(backupDir)) {
            return stream.filter(this::isBackupFile)
                    .sorted(Comparator.comparing(this::modifiedAt).reversed())
                    .map(path -> new BackupFile(path.getFileName().toString(), sizeOf(path),
                            toOffset(modifiedAt(path))))
                    .toList();
        } catch (IOException ex) {
            log.warn("list database backups failed: {}", ex.getMessage());
            return List.of();
        }
    }

    /** 按管理端 backupDays 清理过期备份；由备份任务和日志保留任务共同调用。 */
    public int cleanupExpired() {
        int days = systemSettingsService.backupRetentionDays();
        int deleted = cleanupLocalExpired(days);
        if (offsiteStore.enabled()) {
            try {
                offsiteStore.cleanupExpired(days);
            } catch (Exception ex) {
                log.warn("offsite backup cleanup failed: {}", ex.getMessage());
            }
        }
        return deleted;
    }

    private int cleanupLocalExpired(int days) {
        if (!Files.isDirectory(backupDir)) {
            return 0;
        }
        Instant cutoff = Instant.now().minusSeconds(Math.max(1, days) * 86400L);
        int deleted = 0;
        try (var stream = Files.list(backupDir)) {
            for (Path path : stream.filter(this::isBackupFile).toList()) {
                if (modifiedAt(path).toInstant().isBefore(cutoff)) {
                    deleteQuietly(path);
                    deleted++;
                }
            }
            if (deleted > 0) {
                log.info("database backup cleanup: deleted={}, retentionDays={}", deleted, days);
            }
            return deleted;
        } catch (IOException ex) {
            log.warn("cleanup database backups failed: {}", ex.getMessage());
            return deleted;
        }
    }

    private boolean isBackupFile(Path path) {
        String name = path.getFileName().toString();
        return Files.isRegularFile(path) && name.startsWith(PREFIX)
                && (name.endsWith(SUFFIX_PLAIN) || name.endsWith(SUFFIX_ENCRYPTED));
    }

    private FileTime modifiedAt(Path path) {
        try {
            return Files.getLastModifiedTime(path);
        } catch (IOException ex) {
            return FileTime.from(Instant.EPOCH);
        }
    }

    private long sizeOf(Path path) {
        try {
            return Files.size(path);
        } catch (IOException ex) {
            return 0L;
        }
    }

    private String readPrefix(Path path, int max) {
        try (InputStream input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(max);
            return new String(bytes, StandardCharsets.UTF_8).replaceAll("\\s+", " ").trim();
        } catch (IOException ex) {
            return "";
        }
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            log.warn("delete backup file {} failed: {}", path, ex.getMessage());
        }
    }

    private static DatabaseSpec parseJdbcUrl(String url) {
        String prefix = "jdbc:mysql://";
        if (url == null || !url.startsWith(prefix)) {
            throw new IllegalStateException("仅支持 jdbc:mysql:// 数据源");
        }
        String rest = url.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash < 0) {
            throw new IllegalStateException("数据源 URL 缺少数据库名");
        }
        String authority = rest.substring(0, slash);
        String database = rest.substring(slash + 1);
        int query = database.indexOf('?');
        if (query >= 0) {
            database = database.substring(0, query);
        }
        String host = authority;
        int port = 3306;
        int colon = authority.lastIndexOf(':');
        if (colon > 0 && colon < authority.length() - 1) {
            host = authority.substring(0, colon);
            try {
                port = Integer.parseInt(authority.substring(colon + 1));
            } catch (NumberFormatException ignored) {
                port = 3306;
            }
        }
        return new DatabaseSpec(host, port, database);
    }

    private static java.time.OffsetDateTime toOffset(FileTime value) {
        return value == null ? null : value.toInstant().atZone(ZoneOffset.UTC).toOffsetDateTime();
    }

    private record DatabaseSpec(String host, int port, String database) {
    }

    public record BackupResult(String fileName, long size, java.time.OffsetDateTime createdAt,
            boolean offsiteUploaded) {
    }

    public record BackupFile(String fileName, long size, java.time.OffsetDateTime createdAt) {
    }
}
