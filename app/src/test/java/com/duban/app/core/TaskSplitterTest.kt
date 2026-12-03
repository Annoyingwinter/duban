package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskSplitterTest {
    // 2026-12-03 is a Thursday.
    private val now = at("2026-12-03T10:00")

    private val plan =
        "周四白天：sim2sim + 弄懂原理- [ ] 我：scripts/deploy/sim2sim.py 跑选定模型（加延迟/负载/摩擦扰动）- [ ] 我：sim2sim 不稳 → 换模型，不上真机" +
            "- [ ] 我：读 METHOD.md，能讲清 输入是什么 / 输出是什么 / 为什么比 RL 快- [ ] 我：确认选定模型没用\"机器人相对位置\"输入（真机拿不到）" +
            "验收：扰动下稳定 + 能用自己的话讲方法周四晚：部署准备- [ ] 我：完整读完 DEPLOY_G1.md- [ ] 我：机器人端装好 numpy、onnxruntime、宇树 SDK" +
            "- [ ] 我：模型导出 ONNX- [ ] 我：准备龙门架/安全吊带- [ ] 我：确认有人全程拿遥控，熟悉 L2+B 阻尼急停" +
            "- [ ] 我：和在场的人对分工：谁拿遥控 / 谁看电脑 / 谁喊停验收：全部打勾；缺一项 → 周五只做悬空周五上午：真机" +
            "- [ ] 悬空测试：g1_runner_bridge.py --stage air，看关节方向和节奏- [ ] 悬空正常 → 落地，先跑最短最简单的动作" +
            "- [ ] 不关闭 20° 自动停机- [ ] 每次运行录视频 + 记结果- [ ] 卡点日志：每步耗时 / 报错 / 与文档不符之处目标：链路跑通，不摔机（不追求跳完整段）"

    @Test
    fun splitsAPastedPlanWithoutLineBreaks() {
        val tasks = TaskSplitter.split(plan, now, zone)!!
        assertEquals(15, tasks.size)

        val first = tasks.first()
        assertEquals("scripts/deploy/sim2sim.py 跑选定模型（加延迟/负载/摩擦扰动）", first.title)
        assertEquals(at("2026-12-03T18:00"), first.dueAt)
        assertTrue(first.note.contains("周四白天：sim2sim + 弄懂原理"))
        assertTrue(first.note.contains("验收：扰动下稳定 + 能用自己的话讲方法"))

        val evening = tasks[4]
        assertEquals("完整读完 DEPLOY_G1.md", evening.title)
        assertEquals(at("2026-12-03T23:00"), evening.dueAt)
        assertTrue(evening.note.contains("验收：全部打勾；缺一项 → 周五只做悬空"))
        assertEquals("和在场的人对分工：谁拿遥控 / 谁看电脑 / 谁喊停", tasks[9].title)

        val friday = tasks[10]
        assertEquals("悬空测试：g1_runner_bridge.py --stage air，看关节方向和节奏", friday.title)
        assertEquals(at("2026-12-04T12:00"), friday.dueAt)
        assertTrue(friday.note.contains("目标：链路跑通，不摔机（不追求跳完整段）"))
        assertEquals("卡点日志：每步耗时 / 报错 / 与文档不符之处", tasks.last().title)
    }

    @Test
    fun splitsLinesWithOrdinaryListMarkers() {
        val text = "明天下午\n- 交实验报告\n- 打印论文\n• 还图书馆的书\n1. 给导师发邮件"
        val tasks = TaskSplitter.split(text, now, zone)!!
        assertEquals(listOf("交实验报告", "打印论文", "还图书馆的书", "给导师发邮件"), tasks.map { it.title })
        assertTrue(tasks.all { it.dueAt == at("2026-12-04T18:00") })
    }

    @Test
    fun checkedItemsAreSkipped() {
        val tasks = TaskSplitter.split("- [x] 已经做完的\n- [ ] 还没做的\n- [ ] 另一件", now, zone)!!
        assertEquals(listOf("还没做的", "另一件"), tasks.map { it.title })
    }

    @Test
    fun timesInHeadersAndNextWeek() {
        val tasks = TaskSplitter.split("下周一 9:30：组会\n- [ ] 做 PPT\n- [ ] 跑实验数据", now, zone)!!
        assertTrue(tasks.all { it.dueAt == at("2026-12-07T09:30") })
        assertTrue(tasks.first().note.contains("组会"))
    }

    @Test
    fun noSectionMeansNoDeadline() {
        val tasks = TaskSplitter.split("- [ ] 买牙膏\n- [ ] 取快递", now, zone)!!
        assertTrue(tasks.all { it.dueAt == null && it.note.isEmpty() })
    }

    @Test
    fun singleSentenceIsNotAList() {
        assertNull(TaskSplitter.split("周五前交实验报告", now, zone))
        assertNull(TaskSplitter.split("- [ ] 只有一件", now, zone))
        assertTrue(TaskSplitter.looksLong("周五前交实验报告，记得带封面，还要去打印店，顺便把班费交了，然后去图书馆还书"))
        assertTrue(!TaskSplitter.looksLong("周五前交实验报告"))
    }
}
