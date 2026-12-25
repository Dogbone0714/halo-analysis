package run.halo.bloganalysis.store;

/** 一次頁面瀏覽。{@code depth} 為閱讀深度（0–100），{@code seconds} 為頁面可見的秒數。 */
public record PageView(String id, long time, String visitor, String ip, String path, String post,
                       String source, String referrer, String device, String browser, String os,
                       String country, int depth, int seconds) {

    PageView engaged(int newDepth, int newSeconds) {
        return new PageView(id, time, visitor, ip, path, post, source, referrer, device, browser,
            os, country, Math.max(depth, newDepth), Math.max(seconds, newSeconds));
    }

    PageView withoutIp() {
        return new PageView(id, time, visitor, null, path, post, source, referrer, device, browser,
            os, country, depth, seconds);
    }

    /** 讀完：看到文章結尾，且停留夠久，不是直接滑到底。 */
    public boolean finished() {
        return depth >= 90 && seconds >= 10;
    }
}
