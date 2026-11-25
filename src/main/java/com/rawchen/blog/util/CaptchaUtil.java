package com.rawchen.blog.util;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 加减法验证码工具类
 *
 * <p>验证码是一次性、短期有效的数据，但生成验证码的接口是公开的。
 * 如果不加限制地往内存 Map 里写，恶意请求会让这个静态 Map 无限增长（内存泄漏），
 * 最终把堆内存撑满。这里通过三重约束把缓存规模控制住：
 * <ul>
 *     <li>有效期：{@value #EXPIRE_MILLIS} 毫秒后自动失效；</li>
 *     <li>容量上限：最多保留 {@value #MAX_SIZE} 条，超限时先清理过期项，仍超限则淘汰最接近过期的一条；</li>
 *     <li>一次性：校验后立即删除。</li>
 * </ul>
 *
 * @author RawChen
 */
public class CaptchaUtil {

    /**
     * 验证码有效期（毫秒），默认 5 分钟
     */
    private static final long EXPIRE_MILLIS = 5 * 60 * 1000L;

    /**
     * 缓存容量上限，防止公开接口被恶意刷导致内存无限增长
     */
    private static final int MAX_SIZE = 10_000;

    private static final Map<String, CaptchaEntry> captchaStore = new ConcurrentHashMap<>();
    private static final Random random = new Random();

    /**
     * 生成一个新的验证码会话ID。
     * 使用随机 UUID 而不是时间戳，避免同一毫秒内的并发请求产生 key 冲突，
     * 同时避免会话ID被顺序推断。
     *
     * @return 会话ID
     */
    public static String newSessionId() {
        return "captcha_" + UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 生成验证码
     *
     * @param sessionId 会话ID
     * @return 包含问题和sessionId的Map
     */
    public static Map<String, Object> generateCaptcha(String sessionId) {
        int num1 = random.nextInt(9) + 1;
        int num2 = random.nextInt(9) + 1;
        boolean isAddition = random.nextBoolean();

        int answer;
        String question;

        if (isAddition) {
            answer = num1 + num2;
            question = num1 + " + " + num2 + " = ?";
        } else {
            // 确保不出现负数结果
            if (num1 < num2) {
                int temp = num1;
                num1 = num2;
                num2 = temp;
            }
            answer = num1 - num2;
            question = num1 + " - " + num2 + " = ?";
        }

        captchaStore.put(sessionId, new CaptchaEntry(answer, System.currentTimeMillis() + EXPIRE_MILLIS));
        evictIfNecessary();

        Map<String, Object> result = new HashMap<>();
        result.put("question", question);
        result.put("sessionId", sessionId);

        return result;
    }

    /**
     * 验证验证码（一次性使用，无论对错都会移除）
     *
     * @param sessionId 会话ID
     * @param answer 用户答案
     * @return 是否正确
     */
    public static boolean validateCaptcha(String sessionId, int answer) {
        // 用 remove 原子性地取出并删除，避免并发请求同时通过校验
        CaptchaEntry entry = captchaStore.remove(sessionId);
        if (entry == null || entry.isExpired()) {
            return false;
        }
        return entry.getAnswer() == answer;
    }

    /**
     * 检查验证码（不消耗）
     *
     * @param sessionId 会话ID
     * @param answer 用户答案
     * @return 是否正确
     */
    public static boolean checkCaptcha(String sessionId, int answer) {
        CaptchaEntry entry = captchaStore.get(sessionId);
        if (entry == null || entry.isExpired()) {
            return false;
        }
        return entry.getAnswer() == answer;
    }

    /**
     * 移除验证码
     *
     * @param sessionId 会话ID
     */
    public static void removeCaptcha(String sessionId) {
        captchaStore.remove(sessionId);
    }

    /**
     * 容量控制：超过上限时先清理过期数据，仍超限则淘汰最接近过期的一条。
     */
    private static void evictIfNecessary() {
        if (captchaStore.size() <= MAX_SIZE) {
            return;
        }

        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, CaptchaEntry>> iterator = captchaStore.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, CaptchaEntry> entry = iterator.next();
            if (entry.getValue().isExpired(now)) {
                iterator.remove();
            }
        }

        while (captchaStore.size() > MAX_SIZE) {
            String oldestKey = null;
            long oldestExpireAt = Long.MAX_VALUE;
            for (Map.Entry<String, CaptchaEntry> entry : captchaStore.entrySet()) {
                long expireAt = entry.getValue().getExpireAt();
                if (expireAt < oldestExpireAt) {
                    oldestExpireAt = expireAt;
                    oldestKey = entry.getKey();
                }
            }
            if (oldestKey == null) {
                break;
            }
            captchaStore.remove(oldestKey);
        }
    }

    /**
     * 验证码缓存条目
     */
    private static class CaptchaEntry {

        private final int answer;
        private final long expireAt;

        CaptchaEntry(int answer, long expireAt) {
            this.answer = answer;
            this.expireAt = expireAt;
        }

        int getAnswer() {
            return answer;
        }

        long getExpireAt() {
            return expireAt;
        }

        boolean isExpired() {
            return isExpired(System.currentTimeMillis());
        }

        boolean isExpired(long now) {
            return now >= expireAt;
        }
    }
}
