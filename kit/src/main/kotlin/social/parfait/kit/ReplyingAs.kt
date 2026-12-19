package social.parfait.kit

/**
 * Why another of your accounts can't reply to a post, asked of Bluesky as that account, once: the post and its thread's
 * first, where the thread's rules for replying are. Nothing when it can, or when that can't be told, left to Bluesky to
 * refuse. `name` is the account's, as it's said. The web's `useReplyingAs`.
 */
suspend fun XrpcClient.whyCantReply(post: PostView, name: String): String? {
    val root = post.record.reply?.root?.uri?.takeIf { it != post.uri }
    val seen = quietly { posts(listOfNotNull(post.uri, root)) } ?: return null
    return ReplyingAs.why(post.uri, root, seen, name)
}

internal object ReplyingAs {
    /** Why `name` can't reply to the post at `uri`, from the posts as Bluesky showed them to it: that, and its thread's first. */
    fun why(uri: String, root: String?, seen: List<PostView>, name: String): String? {
        val post = seen.firstOrNull { it.uri == uri } ?: return "$name can't see this post."
        val author = post.author.viewer
        if (author?.blocking != null || author?.blockingByList != null || author?.blockedBy == true) return "$name can't reply to @${post.author.handle}."
        if (post.viewer?.replyDisabled != true) return null
        // The thread's rules are kept with its first post.
        val first = if (root != null) seen.firstOrNull { it.uri == root } else post
        return first?.threadgate?.why(first.author.handle) ?: "Replies to this post are limited for $name."
    }
}
