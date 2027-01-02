package com.yunfie.illustia.nativebridge

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class NativeIntentRouterTest :
    FunSpec({
        test("parses trusted Pixiv artwork, user, and tag routes") {
            NativeIntentRouter.parseText("https://www.pixiv.net/artworks/123") shouldBe
                NativeIntentEvent.Artwork(123)
            NativeIntentRouter.parseText("http://pixiv.net/users/456") shouldBe
                NativeIntentEvent.User(456)
            NativeIntentRouter.parseText("pixiv://illusts/789") shouldBe
                NativeIntentEvent.Artwork(789)
            NativeIntentRouter.parseText("palleria://users/987") shouldBe
                NativeIntentEvent.User(987)
            NativeIntentRouter.parseText("https://www.pixiv.net/tags/初音ミク") shouldBe
                NativeIntentEvent.Tag("初音ミク")
            NativeIntentRouter.parseText("https://www.pixiv.net/tags/%E5%88%9D%E9%9F%B3%E3%83%9F%E3%82%AF") shouldBe
                NativeIntentEvent.Tag("初音ミク")
            NativeIntentRouter.parseText("https://www.pixiv.net/tags/Touhou/artworks") shouldBe
                NativeIntentEvent.Tag("Touhou")
            NativeIntentRouter.parseText("pixiv://tags/Genshin") shouldBe
                NativeIntentEvent.Tag("Genshin")
            NativeIntentRouter.parseText("palleria://tags/%E6%9D%B1%E6%96%B9") shouldBe
                NativeIntentEvent.Tag("東方")
        }

        test("treats artworks and illusts as the same artwork route") {
            NativeIntentRouter.parseText("palleria://artworks/90446978") shouldBe
                NativeIntentEvent.Artwork(90446978)
            NativeIntentRouter.parseText("pixiv://artworks/90446978") shouldBe
                NativeIntentEvent.Artwork(90446978)
            NativeIntentRouter.parseText("palleria://illusts/90446978") shouldBe
                NativeIntentEvent.Artwork(90446978)
        }

        test("parses rickroll=yes flag on the artwork route") {
            NativeIntentRouter.parseText("palleria://artworks/90446978?rickroll=yes") shouldBe
                NativeIntentEvent.Artwork(90446978, playRickroll = true)
            NativeIntentRouter.parseText("palleria://artworks/90446978?foo=1&rickroll=YES") shouldBe
                NativeIntentEvent.Artwork(90446978, playRickroll = true)
            NativeIntentRouter.parseText("palleria://artworks/90446978?rickroll=no") shouldBe
                NativeIntentEvent.Artwork(90446978, playRickroll = false)
            NativeIntentRouter.parseText("palleria://artworks/90446978") shouldBe
                NativeIntentEvent.Artwork(90446978, playRickroll = false)
        }

        test("parses tag routes for plain and percent-encoded tags") {
            NativeIntentRouter.parseText("palleria://tags/初音ミク") shouldBe
                NativeIntentEvent.Tag("初音ミク")
            NativeIntentRouter.parseText("palleria://tags/%E5%88%9D%E9%9F%B3%E3%83%9F%E3%82%AF") shouldBe
                NativeIntentEvent.Tag("初音ミク")
        }

        test("parses search route with option overrides") {
            NativeIntentRouter.parseText("palleria://search/初音ミク") shouldBe
                NativeIntentEvent.Search("初音ミク")
            val event =
                NativeIntentRouter.parseText(
                    "palleria://search/%E5%88%9D%E9%9F%B3%E3%83%9F%E3%82%AF?sort=popular&target=exact&type=manga&duration=week&bookmarks=1000&r18=no&ai=hide",
                ) as NativeIntentEvent.Search
            event.word shouldBe "初音ミク"
            event.options.sort shouldBe com.yunfie.illustia.models.SearchSort.PopularDesc
            event.options.target shouldBe com.yunfie.illustia.models.SearchTarget.ExactTags
            event.options.workType shouldBe com.yunfie.illustia.models.SearchWorkType.Manga
            event.options.duration shouldBe com.yunfie.illustia.models.SearchDuration.Week
            event.options.bookmarkFilter shouldBe com.yunfie.illustia.models.SearchBookmarkFilter.Over1000
            event.options.allowR18 shouldBe false
            event.options.hideAiWorks shouldBe true
        }

        test("rejects Pixiv-looking paths from untrusted origins") {
            NativeIntentRouter.parseText("https://attacker.example/artworks/123") shouldBe null
            NativeIntentRouter.parseText("https://pixiv.net.attacker.example/users/456") shouldBe null
            NativeIntentRouter.parseText("https://attacker.example/tags/初音ミク") shouldBe null
            NativeIntentRouter.parseText("evil://illusts/789") shouldBe null
            NativeIntentRouter.parseText("evil://tags/Touhou") shouldBe null
        }

        test("extracts trusted Pixiv routes from shared text") {
            NativeIntentRouter.parseText("素敵な作品 https://www.pixiv.net/artworks/123。") shouldBe
                NativeIntentEvent.Artwork(123)
            NativeIntentRouter.parseText("Profile: https://www.pixiv.net/users/456)") shouldBe
                NativeIntentEvent.User(456)
            NativeIntentRouter.parseText("タグ検索: https://www.pixiv.net/tags/%E5%88%9D%E9%9F%B3%E3%83%9F%E3%82%AF/artworks を見てね") shouldBe
                NativeIntentEvent.Tag("初音ミク")
        }

        test("does not extract untrusted routes from shared text") {
            NativeIntentRouter.parseText("Look https://attacker.example/artworks/123") shouldBe null
        }

        test("process text normalization removes the leading hash") {
            NativeIntentRouter.normalizeProcessText("  #初音ミク  ") shouldBe "初音ミク"
        }

        test("process text collapses whitespace and removes control characters") {
            NativeIntentRouter.normalizeProcessText("  blue\n archive\u0000\t tag  ") shouldBe
                "blue archive tag"
        }

        test("blank process text is ignored") {
            NativeIntentRouter.normalizeProcessText(" \n\t\u0000 ") shouldBe null
        }

        test("process text is capped without splitting a surrogate pair") {
            val text = "絵".repeat(NativeIntentRouter.MAX_PROCESS_TEXT_CODE_POINTS - 1) + "😀末尾"
            val normalized = NativeIntentRouter.normalizeProcessText(text)!!

            normalized.codePointCount(0, normalized.length) shouldBe
                NativeIntentRouter.MAX_PROCESS_TEXT_CODE_POINTS
            normalized.endsWith("😀") shouldBe true
        }
    })
