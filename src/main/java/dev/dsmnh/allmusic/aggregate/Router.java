package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.IMusicApi;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 输入字符串到音乐源的判定。
 * <p>
 * 判定完全依据输入形态：网易云的歌曲 ID 是纯数字，B 站的 ID 归一化后一定是
 * BV 号或 av 号，两者形态不相交，因此不需要用户手工指定音乐源。
 */
final class Router {

    private static final Pattern BV = Pattern.compile("BV[0-9A-Za-z]{10}", Pattern.CASE_INSENSITIVE);

    private static final Pattern AV = Pattern.compile("av[0-9]+", Pattern.CASE_INSENSITIVE);

    private static final Pattern NUMBER = Pattern.compile("[0-9]+");

    private static final Pattern NET_EASE = Pattern.compile("music\\.163\\.com", Pattern.CASE_INSENSITIVE);

    private static final Pattern BILIBILI = Pattern.compile("bilibili\\.com", Pattern.CASE_INSENSITIVE);

    private Router() {
    }

    /**
     * 判定输入应当交给哪个子源。
     *
     * @param arg 用户输入
     * @return 子源 ID，无法判定时返回 null
     */
    static String route(String arg) {
        if (arg == null) {
            return null;
        }
        String input = arg.trim();
        if (input.isEmpty()) {
            return null;
        }

        AggregateConfig config = AggregateHolder.getConfig();

        if (NET_EASE.matcher(input).find()) {
            return resolve(config, "netapi");
        }
        if (BILIBILI.matcher(input).find()) {
            return resolve(config, "bilibili");
        }
        if (BV.matcher(input).find() || AV.matcher(input).find()) {
            return resolve(config, "bilibili");
        }
        if (NUMBER.matcher(input).matches()) {
            return resolve(config, null);
        }
        for (String id : config.sources) {
            IMusicApi api = SourceRegistry.get(id);
            if (api == null) {
                continue;
            }
            try {
                if (api.checkId(api.getMusicId(input))) {
                    return id;
                }
            } catch (Throwable ignored) {
            }
        }
        return resolve(config, null);
    }

    private static String resolve(AggregateConfig config, String preferred) {
        if (preferred != null && SourceRegistry.get(preferred) != null) {
            return preferred;
        }
        if (config.defaultSource != null && SourceRegistry.get(config.defaultSource) != null) {
            return config.defaultSource;
        }
        List<String> ids = SourceRegistry.ids();
        return ids.isEmpty() ? null : ids.get(0);
    }
}
