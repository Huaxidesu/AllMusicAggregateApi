package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.IMusicApi;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 输入字符串到音乐源的判定与 ID 提取。
 * <p>
 * 判定完全依据输入的原始形态，不依赖子源的 {@code checkId}：网易云的 ID 是纯数字，
 * B 站的 ID 归一化后一定是 BV 号或 av 号，而 B 站子源会把任意字符串里的第一段数字
 * 当作 av 号（{@code https://space.bilibili.com/123456} 会变成 {@code av123456}），
 * 因此交给子源自行判定会互相误判。
 */
final class Router {

    private static final Pattern BV = Pattern.compile("BV[0-9A-Za-z]{10}", Pattern.CASE_INSENSITIVE);

    private static final Pattern AV = Pattern.compile("av[0-9]+", Pattern.CASE_INSENSITIVE);

    private static final Pattern NUMBER = Pattern.compile("[0-9]+");
    private static final Pattern PAGE = Pattern.compile("[?&]p=([0-9]{1,9})(?:[&#]|$)");

    /**
     * 网易云域名，含手机端分享使用的短链域名。
     */
    private static final Pattern NET_EASE_HOST = Pattern.compile(
            "^https?://(?:[a-z0-9-]+\\.)*(?:music\\.163\\.com|163cn\\.tv)(?:[/?#]|$)",
            Pattern.CASE_INSENSITIVE);

    /**
     * B 站域名，含手机端分享使用的短链域名。
     */
    private static final Pattern BILIBILI_HOST = Pattern.compile(
            "^https?://(?:[a-z0-9-]+\\.)*(?:bilibili\\.com|b23\\.tv|bili2233\\.cn|acg\\.tv)(?:[/?#]|$)",
            Pattern.CASE_INSENSITIVE);

    /**
     * B 站的非稿件页面：个人空间、直播间、动态、专栏、搜索等地址不含稿件 ID，
     * 不能按 av 号解析。
     */
    private static final Pattern BILIBILI_NON_VIDEO = Pattern.compile(
            "//(?:space|live|t|passport|message|account|member|search|link|mall|show)\\.bilibili\\.com"
                    + "|//(?:www|m)\\.bilibili\\.com/(?:read|blackboard|account|space|dynamic)"
                    + "|/(?:read|cv|opus)/",
            Pattern.CASE_INSENSITIVE);

    /**
     * B 站的稿件路径。
     */
    private static final Pattern BILIBILI_VIDEO = Pattern.compile(
            "/(?:video|list)/(?:BV[0-9A-Za-z]{10}|av[0-9]+)", Pattern.CASE_INSENSITIVE);

    /**
     * 番剧与剧集地址：B 站子源只支持 BV 号与 av 号，需要单独识别以便给出提示。
     */
    private static final Pattern BANGUMI = Pattern.compile(
            "/bangumi/|/anime/|[?&](?:ep_id|season_id)=|(?:^|[^a-z])(?:ep|ss)[0-9]{3,}",
            Pattern.CASE_INSENSITIVE);

    /**
     * 网易云地址里的资源 ID，兼容 song / program / mv / radio / album / playlist。
     */
    private static final Pattern NET_EASE_PATH_ID = Pattern.compile(
            "/(?:song|program|mv|radio|album|playlist|dj|event|video)/([0-9]+)", Pattern.CASE_INSENSITIVE);

    /**
     * 查询串或哈希里的 id 参数。
     */
    private static final Pattern NET_EASE_QUERY_ID = Pattern.compile("[?&#]id=([0-9]+)");

    private Router() {
    }

    /**
     * 判定输入应当交给哪个子源。
     *
     * @param arg 用户输入
     * @return 子源 ID；无法判定或属于不支持的类型时返回 null
     */
    static String route(String arg) {
        if (arg == null) {
            return null;
        }
        String input = ShortLinks.expand(arg).trim();
        if (input.isEmpty()) {
            return null;
        }

        AggregateConfig config = AggregateHolder.getConfig();

        if (NET_EASE_HOST.matcher(input).find()) {
            return resolve(config, "netapi");
        }
        if (BILIBILI_HOST.matcher(input).find()) {
            if (isBangumi(input) || BILIBILI_NON_VIDEO.matcher(input).find()) {
                return null;
            }
            if (BILIBILI_VIDEO.matcher(input).find() || BV.matcher(input).find() || AV.matcher(input).find()) {
                return resolve(config, "bilibili");
            }
            return null;
        }
        if (BV.matcher(input).find() || AV.matcher(input).find()) {
            return resolve(config, "bilibili");
        }
        if (NUMBER.matcher(input).matches()) {
            // 纯数字是网易云的歌曲 ID 形态，明确不属于"无法判定"，不受默认源影响。
            return resolve(config, "netapi");
        }
        return null;
    }

    /**
     * 按子源规则从输入中取出资源 ID。
     *
     * @param source 子源 ID
     * @param arg    用户输入
     * @return 资源 ID；无法取出时返回 null
     */
    static String extract(String source, String arg) {
        if (source == null || arg == null) {
            return null;
        }
        if ("netapi".equals(source)) {
            return netEaseId(arg);
        }
        if ("bilibili".equals(source)) {
            return bilibiliId(arg);
        }
        IMusicApi api = SourceRegistry.get(source);
        if (api == null) {
            return null;
        }
        try {
            return api.getMusicId(arg);
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * 判断输入是否为番剧或剧集地址。
     *
     * @param arg 用户输入
     * @return 是番剧地址时返回 true
     */
    static boolean isBangumi(String arg) {
        return arg != null && BANGUMI.matcher(arg).find();
    }

    /**
     * 从网易云输入中取出资源 ID，同时支持查询串与路径两种写法
     * （{@code ?id=123} 与 {@code /program/123}）。
     *
     * @param arg 用户输入
     * @return 资源 ID；无法取出时返回 null
     */
    private static String netEaseId(String arg) {
        String input = ShortLinks.expand(arg).trim();
        if (NUMBER.matcher(input).matches()) {
            return input;
        }
        Matcher path = NET_EASE_PATH_ID.matcher(input);
        if (path.find()) {
            return path.group(1);
        }
        Matcher query = NET_EASE_QUERY_ID.matcher(input);
        if (query.find()) {
            return query.group(1);
        }
        return null;
    }

    /**
     * 从 B 站输入中取出稿件 ID。
     *
     * @param arg 用户输入
     * @return BV 号或 av 号；无法取出时返回 null
     */
    private static String bilibiliId(String arg) {
        String input = ShortLinks.expand(arg).trim();
        String page = pageSuffix(input);
        Matcher bv = BV.matcher(input);
        if (bv.find()) {
            String id = bv.group();
            String normalized = id.startsWith("bv") ? "BV" + id.substring(2) : id;
            return normalized + page;
        }
        Matcher av = AV.matcher(input);
        if (av.find()) {
            return av.group().toLowerCase(Locale.ROOT) + page;
        }
        if (NUMBER.matcher(input).matches()) {
            return "av" + input + page;
        }
        return null;
    }

    /**
     * 取链接中的分 P 参数，供子源还原点歌目标。
     *
     * @param input 展开后的输入
     * @return 形如 {@code ?p=3} 的后缀；首页或无参数时为空串
     */
    private static String pageSuffix(String input) {
        Matcher matcher = PAGE.matcher(input);
        if (!matcher.find()) {
            return "";
        }
        try {
            int page = Integer.parseInt(matcher.group(1));
            return page > 1 ? "?p=" + page : "";
        } catch (NumberFormatException e) {
            return "";
        }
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
