package com.dhs0319.bills.core.dynamic

import com.bapis.bilibili.app.dynamic.v2.DescType
import com.bapis.bilibili.app.dynamic.v2.Description
import com.bapis.bilibili.app.dynamic.v2.DynamicItem
import com.bapis.bilibili.app.dynamic.v2.EmoteNode
import com.bapis.bilibili.app.dynamic.v2.Extend
import com.bapis.bilibili.app.dynamic.v2.LinkNode
import com.bapis.bilibili.app.dynamic.v2.LinkNodeType
import com.bapis.bilibili.app.dynamic.v2.Module
import com.bapis.bilibili.app.dynamic.v2.ModuleDesc
import com.bapis.bilibili.app.dynamic.v2.TextNode
import com.bapis.bilibili.app.dynamic.v2.TextParagraph
import com.bapis.bilibili.app.dynamic.v2.WordNode
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.CommentUser
import org.junit.Assert.assertEquals
import org.junit.Test

class DynamicMentionsTest {
    @Test fun hdEmojiUsesImageUriWithoutTreatingLinksAsEmotes() {
        val token = "[doge_金箍]"
        val desc = ModuleDesc.newBuilder()
            .addDesc(Description.newBuilder().setType(DescType.desc_type_emoji)
                .setText(token).setUri("https://example.com/doge.png"))
            .addDesc(Description.newBuilder().setType(DescType.desc_type_web)
                .setText("[链接]").setUri("https://example.com/page"))
            .addDesc(Description.newBuilder().setType(DescType.desc_type_emoji)
                .setText("[无效]").setUri("bilibili://space/12"))
        val item = DynamicItem.newBuilder().addModules(Module.newBuilder().setModuleDesc(desc)).build()
        for (forSpace in listOf(false, true)) {
            assertEquals(listOf(CommentEmote(token, "https://example.com/doge.png")),
                DynamicTextExtras(item, forSpace, visibleText = token).emotes)
        }
    }

    @Test fun extendedOpusFillsMissingEmotesAndKeepsBodyImageForDuplicates() {
        val body = Description.newBuilder().setType(DescType.desc_type_emoji)
            .setText("[正文]").setIconUrl("https://example.com/body.png").build()
        val node = TextNode.newBuilder().setEmote(EmoteNode.newBuilder()
            .setRawText(WordNode.newBuilder().setWords("[补充]")).setEmoteUrl("//example.com/extra.png")).build()
        val item = DynamicItem.newBuilder()
            .addModules(Module.newBuilder().setModuleDesc(ModuleDesc.newBuilder().addDesc(body)))
            .setExtend(Extend.newBuilder().addDesc(body.toBuilder().setIconUrl("https://example.com/other.png"))
                .setDescTextOpus(TextParagraph.newBuilder().addNodes(node))).build()
        assertEquals("[补充]", node.displayText())
        assertEquals(listOf(CommentEmote("[正文]", "https://example.com/body.png"),
            CommentEmote("[补充]", "https://example.com/extra.png")),
            DynamicTextExtras(item, forSpace = false, visibleText = "[正文][补充]").emotes)
    }

    @Test fun forwardedEmotesStayWithTheOriginalPost() {
        val extend = Extend.newBuilder().addOrigDesc(Description.newBuilder().setType(DescType.desc_type_emoji)
            .setOrigText("[原文]").setUri("http://example.com/origin.png")).build()
        val item = DynamicItem.newBuilder().setExtend(extend).build()
        assertEquals(emptyList<CommentEmote>(), DynamicTextExtras(item, forSpace = true).emotes)
        val origin = DynamicTextExtras(DynamicItem.getDefaultInstance(), false, extend.origDescList, "[原文]")
        assertEquals(listOf(CommentEmote("[原文]", "https://example.com/origin.png")), origin.emotes)
    }

    @Test fun combinesDescriptionAndOpusMentionsAndPrefersIds() {
        val desc = ModuleDesc.newBuilder()
            .addDesc(Description.newBuilder().setType(DescType.desc_type_aite).setText("@用户A "))
            .addDesc(Description.newBuilder().setType(DescType.desc_type_user)
                .setOrigText("＠用户B").setUri("bilibili://space/22?from=dynamic"))
            .addDesc(Description.newBuilder().setType(DescType.desc_type_mail).setText("name@example.com"))
        val paragraph = TextParagraph.newBuilder()
            .addNodes(TextNode.newBuilder().setRawText("@用户A")
                .setLink(LinkNode.newBuilder().setLinkTypeEnum(LinkNodeType.AT).setBizId("11")))
            .addNodes(TextNode.newBuilder().setNodeType(TextNode.TextNodeType.AT).setRawText("@用户C"))
        val item = DynamicItem.newBuilder().addModules(Module.newBuilder().setModuleDesc(desc))
            .setExtend(Extend.newBuilder().setDescTextOpus(paragraph)).build()
        assertEquals(listOf(CommentUser(11, "用户A"), CommentUser(22, "用户B"), CommentUser(0, "用户C")),
            DynamicTextExtras(item, forSpace = true).mentions)
    }

    @Test fun bodyEmotesTakePriorityAndExtendedMentionsRemainAvailableOnlyInSpace() {
        fun emote(name: String) = Description.newBuilder().setType(DescType.desc_type_emoji)
            .setText(name).setIconUrl("https://example.com/emote.png")
        val extend = Extend.newBuilder().addDesc(emote("[备用]"))
            .addDesc(Description.newBuilder().setType(DescType.desc_type_aite).setText("@作者").setRid("42"))
        val item = DynamicItem.newBuilder().setExtend(extend).addModules(
            Module.newBuilder().setModuleDesc(ModuleDesc.newBuilder().addDesc(emote("[正文]")).addDesc(emote("[正文]")))
        ).build()
        val extras = DynamicTextExtras(item, forSpace = true)
        assertEquals(listOf("[正文]"), extras.emotes.map { it.text })
        assertEquals(listOf(CommentUser(42, "作者")), extras.mentions)
        val fallback = DynamicTextExtras(item.toBuilder().clearModules().build(), forSpace = false)
        assertEquals(listOf("[备用]"), fallback.emotes.map { it.text })
        assertEquals(emptyList<CommentUser>(), fallback.mentions)
    }

    @Test fun originalAuthorMentionsBelongOnlyToTheForwardedText() {
        val extended = Extend.newBuilder().addOrigDesc(
            Description.newBuilder().setType(DescType.desc_type_aite).setText("@作者").setRid("123")
        ).build()
        val item = DynamicItem.newBuilder().setExtend(extended).build()
        assertEquals(emptyList<CommentUser>(), DynamicTextExtras(item, forSpace = true).mentions)
        val origin = DynamicTextExtras(DynamicItem.getDefaultInstance(), forSpace = true, original = extended.origDescList)
        assertEquals(listOf(CommentUser(123, "作者")), origin.mentions)
    }
}
