package run.halo.bloganalysis.store;

/** 讀者的一次按讚或留言。{@code type} 為 upvote 或 comment。 */
public record Interaction(long time, String visitor, String ip, String type, String post) {
}
