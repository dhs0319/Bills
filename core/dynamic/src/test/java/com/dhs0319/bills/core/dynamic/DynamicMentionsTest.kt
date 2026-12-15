package com.dhs0319.bills.core.dynamic

import com.bapis.bilibili.app.dynamic.v2.DescType
import com.bapis.bilibili.app.dynamic.v2.Description
import com.bapis.bilibili.app.dynamic.v2.DynamicItem
import com.bapis.bilibili.app.dynamic.v2.Extend
import com.bapis.bilibili.app.dynamic.v2.LinkNode
import com.bapis.bilibili.app.dynamic.v2.LinkNodeType
import com.bapis.bilibili.app.dynamic.v2.Module
import com.bapis.bilibili.app.dynamic.v2.ModuleDesc
import com.bapis.bilibili.app.dynamic.v2.TextNode
import com.bapis.bilibili.app.dynamic.v2.TextParagraph
import com.dhs0319.bills.core.model.CommentUser
import org.junit.Assert.assertEquals
import org.junit.Test

class DynamicMentionsTest {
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
            item.mentionedUsers())
    }

    @Test fun originalAuthorMentionsBelongOnlyToTheForwardedText() {
        val extended = Extend.newBuilder().addOrigDesc(
            Description.newBuilder().setType(DescType.desc_type_aite).setText("@作者").setRid("123")
        ).build()
        val item = DynamicItem.newBuilder().setExtend(extended).build()
        assertEquals(emptyList<CommentUser>(), item.mentionedUsers())
        assertEquals(listOf(CommentUser(123, "作者")), DynamicItem.getDefaultInstance().mentionedUsers(extended.origDescList))
    }
}
