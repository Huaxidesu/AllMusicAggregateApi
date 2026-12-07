package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.AllMusic;
import com.coloryr.allmusic.server.core.IMusicApi;
import com.coloryr.allmusic.server.core.music.LyricSave;
import com.coloryr.allmusic.server.core.objs.SearchMusicObj;
import com.coloryr.allmusic.server.core.objs.music.SearchPageObj;
import com.coloryr.allmusic.server.core.objs.music.SongInfoObj;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 聚合音乐源。
 * <p>
 * 本类对外表现为一个音乐源（ID 为 allmusic），内部同时持有网易云与 B 站等多个
 * 子源：点歌时按输入形态自动判定交给哪个子源，搜索结果合并展示，播放链接与歌词
 * 同样按 ID 形态回落到对应子源。子源以自身 ID 一并注册，因此
 * {@code /music bilibili BV1xx} 这类显式指定音乐源的写法照常可用。
 */
public class AggregateApi implements IMusicApi {

    /**
     * 聚合源自身的 ID。
     */
    public static final String ID = "allmusic";

    /**
     * 搜索结果的来源标记，避免同名歌曲无法区分。
     */
    private static String tag(String source) {
        if ("bilibili".equals(source)) {
            return "[B站] ";
        }
        if ("netapi".equals(source)) {
            return "[网易云] ";
        }
        return "[" + source + "] ";
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public void reload(File path) {
        AggregateHolder.init(path);
        registerSources();
        List<String> ids = SourceRegistry.ids();
        if (ids.isEmpty()) {
            AllMusic.log.data("<light_purple>[聚合API]<red>聚合源已就绪，但没有可用子源；"
                    + "请把子源 jar 放入 " + new File(path, AggregateHolder.getConfig().subDirectory));
        } else {
            AllMusic.log.data("<light_purple>[聚合API]<yellow>聚合源已就绪，子源：" + String.join("、", ids)
                    + "，默认源：" + AggregateHolder.getConfig().defaultSource);
        }
    }

    /**
     * 把装载到的子源按自身 ID 注册到 AllMusic。
     * <p>
     * 本 jar 内置了与子源同名的占位类，插件装载时已把该 ID 放进映射表，因此这里
     * 只替换已有的键，不会改变映射表结构 —— 插件正在遍历该表调用 reload，
     * 新增键会抛 ConcurrentModificationException。映射表中尚不存在的子源排到下一 tick 注册。
     */
    private void registerSources() {
        final List<String> pending = new ArrayList<>();
        for (String id : SourceRegistry.ids()) {
            IMusicApi api = SourceRegistry.get(id);
            if (api == null || id.equals(ID)) {
                continue;
            }
            if (AllMusic.MUSIC_APIS.containsKey(id)) {
                AllMusic.MUSIC_APIS.put(id, api);
                AllMusic.log.data("<light_purple>[聚合API]<yellow>注册音乐源：" + id);
            } else {
                pending.add(id);
            }
        }
        if (pending.isEmpty()) {
            return;
        }
        try {
            AllMusic.side.runTask(() -> {
                for (String id : pending) {
                    IMusicApi api = SourceRegistry.get(id);
                    if (api != null) {
                        AllMusic.MUSIC_APIS.put(id, api);
                        AllMusic.log.data("<light_purple>[聚合API]<yellow>注册音乐源：" + id);
                    }
                }
            });
        } catch (Throwable e) {
            AllMusic.log.data("<light_purple>[聚合API]<red>延迟注册子源失败：" + pending);
            e.printStackTrace();
        }
    }

    @Override
    public String getMusicId(String arg) {
        String source = Router.route(arg);
        if (source == null) {
            if (Router.isBangumi(arg)) {
                AllMusic.log.data("<light_purple>[聚合API]<yellow>番剧与剧集地址暂不支持点歌，"
                        + "请改用单集视频的 BV 号或 av 号");
            }
            return arg;
        }
        String id = Router.extract(source, arg);
        return id == null ? arg : id;
    }

    @Override
    public boolean checkId(String id) {
        String source = Router.route(id);
        IMusicApi api = SourceRegistry.get(source);
        if (api == null) {
            return false;
        }
        String musicId = Router.extract(source, id);
        if (musicId == null) {
            return false;
        }
        try {
            return api.checkId(musicId);
        } catch (Throwable e) {
            e.printStackTrace();
            return false;
        }
    }

    @Override
    public SongInfoObj getMusic(String id, String player, boolean isList) {
        String source = Router.route(id);
        IMusicApi api = SourceRegistry.get(source);
        if (api == null) {
            return null;
        }
        String musicId = Router.extract(source, id);
        if (musicId == null) {
            return null;
        }
        try {
            return api.getMusic(musicId, player, isList);
        } catch (Throwable e) {
            AllMusic.log.data("<light_purple>[聚合API]<red>获取歌曲信息失败：" + id + " (" + source + ")");
            e.printStackTrace();
            return null;
        }
    }

    @Override
    public SearchPageObj search(String[] args) {
        if (args == null || args.length == 0) {
            return new SearchPageObj(new ArrayList<>(), 0, ID);
        }
        List<String> ids = searchOrder();
        int perSource = AggregateHolder.getConfig().searchPerSource;
        List<SearchMusicObj> merged = new ArrayList<>();
        boolean any = false;
        for (String id : ids) {
            IMusicApi api = SourceRegistry.get(id);
            if (api == null) {
                continue;
            }
            try {
                SearchPageObj page = api.search(args);
                if (page == null) {
                    continue;
                }
                any = true;
                // SearchPageObj 只暴露 getRes(int) 与 getIndex()，后者是当前页条数（上限 10）。
                int take = Math.min(page.getIndex(), perSource);
                for (int i = 0; i < take; i++) {
                    SearchMusicObj item = page.getRes(i);
                    if (item == null) {
                        continue;
                    }
                    merged.add(new SearchMusicObj(item.id, item.name, item.author,
                            tag(id) + (item.al == null ? "" : item.al)));
                }
            } catch (Throwable e) {
                AllMusic.log.data("<light_purple>[聚合API]<red>搜索失败：" + id);
                e.printStackTrace();
            }
        }
        if (!any) {
            return null;
        }
        int maxpage = (merged.size() + 9) / 10;
        return new SearchPageObj(merged, maxpage, ID);
    }

    @Override
    public String getPlayUrl(String id) {
        String source = Router.route(id);
        IMusicApi api = SourceRegistry.get(source);
        if (api == null) {
            return null;
        }
        String musicId = Router.extract(source, id);
        if (musicId == null) {
            return null;
        }
        try {
            return api.getPlayUrl(musicId);
        } catch (Throwable e) {
            AllMusic.log.data("<light_purple>[聚合API]<red>获取播放链接失败：" + id + " (" + source + ")");
            e.printStackTrace();
            return null;
        }
    }

    @Override
    public Map<String, String> getPlayHeaders(String id, String url) {
        String source = Router.route(id);
        IMusicApi api = SourceRegistry.get(source);
        if (api == null) {
            return Collections.emptyMap();
        }
        String musicId = Router.extract(source, id);
        return SourceRegistry.forwardPlayHeaders(api, musicId, url);
    }

    @Override
    public List<String> getPlayBackupUrls(String id) {
        String source = Router.route(id);
        IMusicApi api = SourceRegistry.get(source);
        if (api == null) {
            return Collections.emptyList();
        }
        String musicId = Router.extract(source, id);
        return SourceRegistry.forwardPlayBackupUrls(api, musicId);
    }

    @Override
    public LyricSave getLyric(String id) {
        String source = Router.route(id);
        IMusicApi api = SourceRegistry.get(source);
        if (api == null) {
            return new LyricSave();
        }
        String musicId = Router.extract(source, id);
        if (musicId == null) {
            return new LyricSave();
        }
        try {
            LyricSave lyric = api.getLyric(musicId);
            return lyric == null ? new LyricSave() : lyric;
        } catch (Throwable e) {
            e.printStackTrace();
            return new LyricSave();
        }
    }

    @Override
    public void setList(String id, Object sender) {
        String source = Router.route(id);
        IMusicApi api = SourceRegistry.get(source);
        if (api == null) {
            return;
        }
        String musicId = Router.extract(source, id);
        if (musicId == null) {
            return;
        }
        try {
            api.setList(musicId, sender);
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    @Override
    public boolean isBusy() {
        for (String id : SourceRegistry.ids()) {
            IMusicApi api = SourceRegistry.get(id);
            if (api != null && api.isBusy()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void command(Object sender, String name, String[] args) {
        AllMusic.log.data("<light_purple>[聚合API]<yellow>" + name + " 使用聚合源，可用子源："
                + String.join("、", SourceRegistry.ids()));
    }

    @Override
    public List<String> tab(Object sender, String name, String[] args) {
        List<String> list = new ArrayList<>(SourceRegistry.ids());
        Set<String> seen = new HashSet<>(list);
        for (String id : AggregateHolder.getConfig().sources) {
            if (seen.add(id)) {
                list.add(id);
            }
        }
        return list;
    }

    private List<String> searchOrder() {
        List<String> ids = new ArrayList<>();
        for (String id : AggregateHolder.getConfig().sources) {
            if (SourceRegistry.get(id) != null) {
                ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            ids.addAll(SourceRegistry.ids());
        }
        return ids;
    }
}
