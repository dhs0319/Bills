package com.dhs0319.bills.core.dynamic

import com.bapis.bilibili.app.dynamic.v2.DescType
import com.bapis.bilibili.app.dynamic.v2.Description
import com.bapis.bilibili.app.dynamic.v2.DynamicItem
import com.bapis.bilibili.app.dynamic.v2.LinkNodeType
import com.bapis.bilibili.app.dynamic.v2.ModuleOpusSummary
import com.bapis.bilibili.app.dynamic.v2.TextNode
import com.dhs0319.bills.core.common.media.httpsImageUrlOrNull
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.CommentUser

private val spaceLink = Regex("""^(?:bilibili://space/|(?:https?:)?//space\.bilibili\.com/)(\d+)""")

internal class DynamicTextExtras(
    item: DynamicItem, forSpace: Boolean, original: List<Description> = emptyList()
) {
    private var users: MutableMap<String, CommentUser>? = null
    private var icons: MutableMap<String, CommentEmote>? = null

    val mentions get() = users?.values?.toList().orEmpty()
    val emotes get() = icons?.values?.toList().orEmpty()

    private fun addUser(text: String, id: String, uri: String) {
        val name = text.trim().trimStart('@', '＠').trimStart()
        if (name.isEmpty() || (users?.get(name)?.mid ?: 0L) > 0L) return
        val mid = id.toLongOrNull()?.takeIf { it > 0L }
            ?: spaceLink.find(uri)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val found = users ?: mutableMapOf<String, CommentUser>().also { users = it }
        found[name] = CommentUser(mid, name)
    }

    private fun addEmote(emote: CommentEmote?) {
        if (emote == null) return
        val found = icons ?: mutableMapOf<String, CommentEmote>().also { icons = it }
        found.putIfAbsent(emote.text, emote)
    }

    init {
        fun descriptions(parts: List<Description>, includeEmotes: Boolean = true) {
            for (part in parts) {
                if (includeEmotes) addEmote(mapDescriptionEmote(part))
                if (forSpace && (part.type == DescType.desc_type_aite || part.type == DescType.desc_type_user)) {
                    addUser(part.text.ifBlank { part.origText }, part.rid, part.uri)
                }
            }
        }

        fun nodes(parts: List<TextNode>, includeEmotes: Boolean = true) {
            for (node in parts) {
                if (includeEmotes) addEmote(mapTextNodeEmote(node))
                if (forSpace && (node.nodeType == TextNode.TextNodeType.AT || node.link.linkTypeEnum == LinkNodeType.AT)) {
                    addUser(node.rawText.ifBlank { node.link.showText.words }, node.link.bizId, node.link.link)
                }
            }
        }

        fun summary(opus: ModuleOpusSummary, includeEmotes: Boolean = true) {
            nodes(opus.title.text.nodesList, includeEmotes)
            nodes(opus.summary.text.nodesList, includeEmotes)
        }

        // 表情和提及共用一次正文遍历，只有正文没有表情时才使用扩展描述中的表情。
        for (module in item.modulesList) {
            when {
                module.hasModuleDesc() -> descriptions(module.moduleDesc.descList)
                module.hasModuleParagraph() -> nodes(module.moduleParagraph.paragraph.text.nodesList)
                module.hasModuleOpusSummary() -> summary(module.moduleOpusSummary)
            }
        }
        if (forSpace || icons == null) descriptions(item.extend.descList, includeEmotes = icons == null)
        if (forSpace) {
            nodes(item.extend.descTextOpus.nodesList, includeEmotes = false)
            if (item.extend.hasOpusSummary()) summary(item.extend.opusSummary, includeEmotes = false)
            descriptions(original, includeEmotes = false)
        }
    }
}

private fun mapDescriptionEmote(description: Description): CommentEmote? {
    if (description.type != DescType.desc_type_emoji && description.emojiTypeValue == 0) return null
    val text = description.text.ifBlank { description.origText }.takeIf { it.isNotBlank() } ?: return null
    val url = description.iconUrl.takeIf { it.isNotBlank() }?.httpsImageUrlOrNull() ?: return null
    return CommentEmote(text, url, description.emojiSize.toLong().takeIf { it > 0L } ?: 1L)
}

internal fun mapTextNodeEmote(node: TextNode): CommentEmote? {
    if (!node.hasEmote()) return null
    val emote = node.emote
    val text = node.rawText.takeIf { it.isNotBlank() }
        ?: emote.rawText.words.takeIf { it.isNotBlank() }
        ?: return null
    val url = emote.emoteUrl.takeIf { it.isNotBlank() }?.httpsImageUrlOrNull() ?: return null
    return CommentEmote(
        text = text,
        url = url,
        size = emote.emoteWidth.emojiSize.toLong().takeIf { it > 0L } ?: 1L
    )
}
