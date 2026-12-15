package com.dhs0319.bills.core.dynamic

import com.bapis.bilibili.app.dynamic.v2.DescType
import com.bapis.bilibili.app.dynamic.v2.Description
import com.bapis.bilibili.app.dynamic.v2.DynamicItem
import com.bapis.bilibili.app.dynamic.v2.LinkNodeType
import com.bapis.bilibili.app.dynamic.v2.ModuleOpusSummary
import com.bapis.bilibili.app.dynamic.v2.TextNode
import com.dhs0319.bills.core.model.CommentUser

private val spaceLink = Regex("""^(?:bilibili://space/|(?:https?:)?//space\.bilibili\.com/)(\d+)""")

internal fun DynamicItem.mentionedUsers(original: List<Description> = emptyList()): List<CommentUser> {
    val users = mutableMapOf<String, CommentUser>()

    fun add(text: String, id: String, uri: String) {
        val name = text.trim().trimStart('@', '＠').trimStart()
        if (name.isEmpty() || (users[name]?.mid ?: 0L) > 0L) return
        val mid = id.toLongOrNull()?.takeIf { it > 0L }
            ?: spaceLink.find(uri)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        users[name] = CommentUser(mid, name)
    }

    fun descriptions(parts: List<Description>) {
        for (part in parts) {
            if (part.type == DescType.desc_type_aite || part.type == DescType.desc_type_user) {
                add(part.text.ifBlank { part.origText }, part.rid, part.uri)
            }
        }
    }

    fun nodes(parts: List<TextNode>) {
        for (node in parts) {
            if (node.nodeType == TextNode.TextNodeType.AT || node.link.linkTypeEnum == LinkNodeType.AT) {
                add(node.rawText.ifBlank { node.link.showText.words }, node.link.bizId, node.link.link)
            }
        }
    }

    fun summary(opus: ModuleOpusSummary) {
        nodes(opus.title.text.nodesList)
        nodes(opus.summary.text.nodesList)
    }

    for (module in modulesList) {
        when {
            module.hasModuleDesc() -> descriptions(module.moduleDesc.descList)
            module.hasModuleParagraph() -> nodes(module.moduleParagraph.paragraph.text.nodesList)
            module.hasModuleOpusSummary() -> summary(module.moduleOpusSummary)
        }
    }
    descriptions(extend.descList)
    nodes(extend.descTextOpus.nodesList)
    if (extend.hasOpusSummary()) summary(extend.opusSummary)
    descriptions(original)
    return users.values.toList()
}
