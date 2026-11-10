package com.offerdesk.module.admin.auth.service.impl;

import com.offerdesk.module.admin.auth.service.AdminCaptchaService;

import com.offerdesk.module.admin.auth.domain.vo.AdminCaptchaVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 管理端登录图形验证码。
 *
 * <p>实现要点：
 * <ol>
 *   <li>4 位大写字母/数字，去掉了 0/O/1/I/L 这类易混字符；</li>
 *   <li>答案只存 Redis（2 分钟），校验一次即删除，防止同一张图被反复使用；</li>
 *   <li>图片由 JDK 自带的 AWT 在内存里绘制，不落地、不引第三方依赖。</li>
 * </ol>
 * 验证码挡的是脚本化的口令爆破，不承担身份验证职责；真正的凭证仍是口令（可选再加 MFA）。
 *
 * <p>图片用 JDK 自带的 AWT 逻辑字体绘制；整包运行在标准 JRE 没问题，
 * 若使用 Alpine 等精简镜像，需要安装 fontconfig 与 TTF 字体，见 README 部署说明。
 */
@Service
public class AdminCaptchaServiceImpl implements AdminCaptchaService {

    private static final String PREFIX = "admin:captcha:";
    private static final Duration TTL = Duration.ofMinutes(2);
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 4;
    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;
    /** 本地联调/自动化验证用：把答案一并返回；生产必须保持 false。 */
    private final boolean debugCode;

    public AdminCaptchaServiceImpl(StringRedisTemplate redis,
            @Value("${offerdesk.admin.captcha.debug-code:false}") boolean debugCode) {
        this.redis = redis;
        this.debugCode = debugCode;
    }

    /** 生成一张新验证码：返回 id、data URL 图片，以及（仅本地）答案。 */
    public AdminCaptchaVO issue() {
        String code = randomCode();
        String captchaId = UUID.randomUUID().toString().replace("-", "");
        try {
            redis.opsForValue().set(PREFIX + captchaId, code, TTL);
        } catch (DataAccessException ex) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "验证码服务暂不可用，请稍后重试");
        }
        return new AdminCaptchaVO(captchaId, render(code), debugCode ? code : null);
    }

    /** 校验并立即作废：无论对错，同一张图片只能尝试一次。 */
    public boolean verify(String captchaId, String code) {
        if (captchaId == null || captchaId.isBlank() || code == null || code.isBlank()) {
            return false;
        }
        String key = PREFIX + captchaId.trim();
        String expected;
        try {
            // 不用 GETDEL：部分本地 Redis 版本不支持（会直接 500）。
            // 但「先读后删」是两次往返，两个并发请求可能读到同一份答案；
            // 这里用 DELETE 的返回值作闸门：只有真正删掉 key 的请求才继续比对，
            // 同一张验证码因此只可能被消费一次。
            expected = redis.opsForValue().get(key);
            Boolean removed = redis.delete(key);
            if (!Boolean.TRUE.equals(removed)) {
                return false;
            }
        } catch (DataAccessException ex) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "验证码服务暂不可用，请稍后重试");
        }
        return expected != null && expected.equalsIgnoreCase(code.trim());
    }

    private static String randomCode() {
        StringBuilder builder = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            builder.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return builder.toString();
    }

    /** 画一张 120x40 的验证码：浅色底、干扰线、噪点、字符随机轻微倾斜。 */
    private static String render(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(new Color(248, 249, 252));
            graphics.fillRect(0, 0, WIDTH, HEIGHT);

            graphics.setStroke(new BasicStroke(1.2f));
            for (int i = 0; i < 5; i++) {
                graphics.setColor(new Color(180 + RANDOM.nextInt(60), 190 + RANDOM.nextInt(50),
                        200 + RANDOM.nextInt(40)));
                graphics.drawLine(RANDOM.nextInt(WIDTH), RANDOM.nextInt(HEIGHT),
                        RANDOM.nextInt(WIDTH), RANDOM.nextInt(HEIGHT));
            }

            graphics.setFont(new Font("SansSerif", Font.BOLD, 26));
            for (int i = 0; i < code.length(); i++) {
                graphics.setColor(new Color(30 + RANDOM.nextInt(60), 60 + RANDOM.nextInt(60),
                        120 + RANDOM.nextInt(80)));
                int x = 14 + i * 26;
                int y = 29 + RANDOM.nextInt(7) - 3;
                graphics.rotate(Math.toRadians(RANDOM.nextInt(16) - 8), x, y);
                graphics.drawString(String.valueOf(code.charAt(i)), x, y);
                graphics.setTransform(new AffineTransform());
            }

            for (int i = 0; i < 30; i++) {
                graphics.setColor(new Color(140 + RANDOM.nextInt(80), 150 + RANDOM.nextInt(60),
                        170 + RANDOM.nextInt(60)));
                int x = RANDOM.nextInt(WIDTH);
                int y = RANDOM.nextInt(HEIGHT);
                graphics.fillOval(x, y, 1 + RANDOM.nextInt(2), 1 + RANDOM.nextInt(2));
            }
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (IOException ex) {
            throw new IllegalStateException("验证码图片生成失败", ex);
        }
    }
}
