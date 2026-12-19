package com.qinglv.trip.bootstrap;

import com.qinglv.trip.common.util.PlaceNameMatcher;
import com.qinglv.trip.common.util.PlaceNameMatcher.MatchResult;
import com.qinglv.trip.common.util.PlaceNameMatcher.MatchTier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for unified boundary-aware {@link PlaceNameMatcher}.
 * Verifies real Chinese geographic collision cases across mountains, lakes, museums, and towns.
 */
class PlaceNameMatcherTest {

    @Test
    void huashanMatchesTrueHuashanAndRejectsOtherMountainsAndNonScenicEntities() {
        // TRUE hits
        MatchResult exactAnchor = PlaceNameMatcher.match("华山", "西岳华山风景名胜区", "华山", "渭南", "陕西");
        assertTrue(exactAnchor.isStrictMatch());
        assertEquals(MatchTier.EXACT, exactAnchor.tier());

        MatchResult canonicalPrefix = PlaceNameMatcher.match("华山", "西岳华山风景名胜区", null, "渭南", "陕西");
        assertTrue(canonicalPrefix.isStrictMatch());
        assertEquals(MatchTier.EXACT, canonicalPrefix.tier());

        MatchResult cityQualified = PlaceNameMatcher.match("华山", "渭南华山景区", null, "渭南", "陕西");
        assertTrue(cityQualified.isStrictMatch());
        assertTrue(cityQualified.cityQualified());

        MatchResult provinceQualified = PlaceNameMatcher.match("华山", "陕西华山风景名胜区", null, "渭南", "陕西");
        assertTrue(provinceQualified.isStrictMatch());
        assertTrue(provinceQualified.cityQualified());

        MatchResult withSuffixQuery = PlaceNameMatcher.match("华山风景区", "西岳华山风景名胜区", "华山", "渭南", "陕西");
        assertTrue(withSuffixQuery.isStrictMatch());
        assertEquals(MatchTier.EXACT, withSuffixQuery.tier());

        // FALSE POSITIVES MUST BE REJECTED IN STRICT MODE
        for (String[] bad : new String[][]{
                {"南华山风景名胜区", "南华山", "固原", "宁夏"},
                {"九华山风景区", "九华山", "池州", "安徽"},
                {"少华山国家森林公园(潜龙寺玻璃栈道)", "少华山", "渭南", "陕西"},
                {"东华山山地体育公园与红格温泉", "东华山", "攀枝花", "四川"},
                {"商城西九华山与金刚台", "西九华山", "信阳", "河南"},
                {"太华山旅游区", null, "茂名", "广东"},
                {"华山医院", null, "上海", "上海"},
                {"华山路历史街区", null, "上海", "上海"},
                {"华山村", null, "济南", "山东"}
        }) {
            MatchResult mr = PlaceNameMatcher.match("华山", bad[0], bad[1], bad[2], bad[3]);
            assertFalse(mr.isStrictMatch(), "Should reject '" + bad[0] + "' for '华山', got " + mr);
        }
    }

    @Test
    void xihuTaishanHuanglongAndDalianBoundaryGuardsWork() {
        // 西湖: Hangzhou bare EXACT > Huizhou city-qualified EXACT; reject 瘦西湖 / 东西湖 / 醉美西湖 / 西湖游乐园
        MatchResult hzXihu = PlaceNameMatcher.match("西湖", "西湖风景名胜区", null, "杭州", "浙江");
        MatchResult huizhouXihu = PlaceNameMatcher.match("西湖", "惠州西湖风景名胜区", null, "惠州", "广东");
        assertTrue(hzXihu.isStrictMatch());
        assertTrue(huizhouXihu.isStrictMatch());
        assertTrue(hzXihu.score() > huizhouXihu.score(), "Bare 西湖 should outrank city-qualified 惠州西湖");

        assertFalse(PlaceNameMatcher.match("西湖", "瘦西湖风景区", null, "扬州", "江苏").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("西湖", "东西湖郁金香主题公园", null, "武汉", "湖北").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("西湖", "醉美西湖观光游乐园", null, "武汉", "湖北").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("西湖", "西湖游乐园", null, "铜陵", "安徽").isStrictMatch());

        // 泰山: reject 人猿泰山, 泰山庙, 泰山楼
        assertTrue(PlaceNameMatcher.match("泰山", "泰山风景名胜区", null, "泰安", "山东").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("泰山", "人猿泰山丛林的呼唤", null, "上海", "上海").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("泰山", "泰山庙", null, "阳泉", "山西").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("泰山", "泰山楼", null, "泉州", "福建").isStrictMatch());

        // 黄龙: match 黄龙国家级风景名胜区; reject 黄龙洞, 黄龙岘, 黄龙玉博物馆
        assertTrue(PlaceNameMatcher.match("黄龙", "黄龙国家级风景名胜区", "黄龙", "阿坝", "四川").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("黄龙", "黄龙洞与宝峰湖", "黄龙洞", "张家界", "湖南").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("黄龙", "黄龙岘茶文化博物馆", null, "南京", "江苏").isStrictMatch());
        assertFalse(PlaceNameMatcher.match("黄龙", "龙陵县运启黄龙玉博物馆", null, "保山", "云南").isStrictMatch());

        // 大连 vs 五大连池
        assertFalse(PlaceNameMatcher.match("大连", "五大连池风景区", "五大连池", "黑河", "黑龙江").isStrictMatch());
    }

    @Test
    void compositeTitlesAndParentheticalAliasesMatchStrictly() {
        assertTrue(PlaceNameMatcher.match("兵马俑", "秦始皇帝陵博物院(兵马俑)", null, "西安", "陕西").isStrictMatch());
        assertTrue(PlaceNameMatcher.match("大雁塔", "大雁塔、大唐不夜城与长安十二时辰", null, "西安", "陕西").isStrictMatch());
        assertTrue(PlaceNameMatcher.match("大唐不夜城", "大雁塔、大唐不夜城与长安十二时辰", null, "西安", "陕西").isStrictMatch());
        assertTrue(PlaceNameMatcher.match("故宫", "故宫博物院", null, "北京", "北京").isStrictMatch());
        assertTrue(PlaceNameMatcher.match("洪崖洞", "洪崖洞民俗风貌区与千厮门大桥", null, "重庆", "重庆").isStrictMatch());
        assertTrue(PlaceNameMatcher.match("国家博物馆", "中国国家博物馆", null, "北京", "北京").isStrictMatch());
    }

    @Test
    void isSameEntityProtectsAmapDeduplicationInSameCity() {
        // Same city (渭南): 华山 vs 少华山 MUST NOT merge!
        assertFalse(PlaceNameMatcher.isSameEntity("西岳华山风景名胜区", "少华山国家森林公园", "渭南", "陕西"));
        assertFalse(PlaceNameMatcher.isSameEntity("华山", "少华山国家森林公园", "渭南", "陕西"));
        // True duplicates MUST merge
        assertTrue(PlaceNameMatcher.isSameEntity("西岳华山风景名胜区", "华山景区", "渭南", "陕西"));
        assertTrue(PlaceNameMatcher.isSameEntity("秦始皇帝陵博物院(兵马俑)", "秦始皇兵马俑博物馆", "西安", "陕西"));
        assertTrue(PlaceNameMatcher.isSameEntity("钟山风景区(中山陵/明孝陵/美龄宫)", "中山陵", "南京", "江苏"));
    }

    @Test
    void crossCityAmbiguityDetectionTriggersOnlyForCloseCrossCityTies() {
        record Sample(String city, double score) {}
        List<Sample> tied = List.of(new Sample("丹东", 91.0), new Sample("朝阳", 88.0));
        assertEquals(2, PlaceNameMatcher.detectCrossCityAmbiguity(tied, Sample::city, Sample::score, 6.0).size());

        List<Sample> clearWinner = List.of(new Sample("杭州", 98.0), new Sample("惠州", 84.0));
        assertTrue(PlaceNameMatcher.detectCrossCityAmbiguity(clearWinner, Sample::city, Sample::score, 6.0).isEmpty());
    }
}
