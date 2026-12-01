package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.AllMusic;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 短链接展开。
 * <p>
 * 网易云与 B 站的手机端分享给的是短链（163cn.tv、b23.tv），短链本身不含任何
 * 可判定来源的特征，直接交给子源会被误判：B 站子源的归一化逻辑会从字符串中
 * 抓取第一段数字当作 av 号。因此判定之前先跟随跳转拿到最终地址。
 */
final class ShortLinks {

    /**
     * 需要展开的短链域名。
     */
    private static final Pattern SHORT = Pattern.compile(
            "^https?://(?:[a-z0-9-]+\\.)?(?:b23\\.tv|bili2233\\.cn|acg\\.tv|163cn\\.tv)/",
            Pattern.CASE_INSENSITIVE);

    /**
     * 展开结果的上限条数，避免长时间运行时无限增长。
     */
    private static final int CACHE_LIMIT = 256;

    private static final Map<String, String> CACHE = new LinkedHashMap<String, String>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > CACHE_LIMIT;
        }
    };

    private ShortLinks() {
    }

    /**
     * 判断输入是否为需要展开的短链。
     *
     * @param input 用户输入
     * @return 是短链时返回 true
     */
    static boolean isShort(String input) {
        return input != null && SHORT.matcher(input.trim()).find();
    }

    /**
     * 展开短链。
     *
     * @param input 用户输入
     * @return 最终地址；未发生跳转或失败时返回原输入
     */
    static String expand(String input) {
        if (!isShort(input)) {
            return input;
        }
        if (!Boolean.TRUE.equals(AggregateHolder.getConfig().resolveShortLinks)) {
            return input;
        }
        String key = input.trim();
        synchronized (CACHE) {
            String cached = CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }
        String result = follow(key);
        if (result == null) {
            return input;
        }
        synchronized (CACHE) {
            CACHE.put(key, result);
        }
        return result;
    }

    /**
     * 逐级跟随跳转。
     *
     * @param url 起始地址
     * @return 最终地址；无法解析时返回 null
     */
    private static String follow(String url) {
        String current = url;
        for (int i = 0; i < 5; i++) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(current).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                conn.setRequestProperty("User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                                + "Chrome/120.0.0.0 Safari/537.36");
                int code = conn.getResponseCode();
                String location = conn.getHeaderField("Location");
                if (code < 300 || code >= 400 || location == null || location.isEmpty()) {
                    return code == 200 && !current.equals(url) ? current : null;
                }
                current = new URL(new URL(current), location).toString();
                if (!isShort(current)) {
                    return current;
                }
            } catch (Throwable e) {
                AllMusic.log.data("<light_purple>[聚合API]<yellow>短链展开失败：" + url);
                return null;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        return current;
    }
}