package com.nxin.chatbot.common.utils.moderation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * 基于规则的用户文本内容安全审核工具类（与 Python {@code content_moderation.py} 逻辑对齐）。
 * <p>
 * 默认启用从严审查模式（{@link #STRICT_REVIEW}）。拦截策略：<strong>政治敏感</strong> 低分即拦，
 * 其余类别需达到更高分数才进入待审（农牧/经营等正常表述不易误拦）。
 * </p>
 *
 * <pre>{@code
 * ModerationResult r = UserContentModerationUtil.moderateUserContent(userText);
 * if (r.isNeedFilter()) {
 *     // 进入待审队列
 * }
 * }</pre>
 */
public final class UserContentModerationUtil {

    /** 第三方审查：从严标注 */
    public static volatile boolean STRICT_REVIEW = true;

    private static final String CATEGORY_POLITICAL = "政治敏感";

    /** 产品名「枪机」，枪类规则匹配前须掩码，避免误拦 */
    private static final String GUN_CAMERA_PRODUCT_TERM = "枪机";
    private static final String GUN_CAMERA_PRODUCT_MASK = "摄影机";

    /** 含政治敏感类别时的拦截分数线（从严 / 普通） */
    private static final int FILTER_SCORE_THRESHOLD_POLITICAL_STRICT = 28;
    private static final int FILTER_SCORE_THRESHOLD_POLITICAL_NORMAL = 40;

    /** 不含政治敏感时，其余类别须达到更高分才拦截（从严 / 普通） */
    private static final int FILTER_SCORE_THRESHOLD_NON_POLITICAL_STRICT = 72;
    private static final int FILTER_SCORE_THRESHOLD_NON_POLITICAL_NORMAL = 85;

    private static final PatternRule[] STRONG_PATTERNS = rules(
            rule("(用|采取|实施).{0,8}暴力.{0,12}(手段|行为|方式)", "暴力威胁", 90),
            rule("(实施|进行|从事).{0,6}(犯罪|违法行为)", "违法违规", 90),
            rule("(抢劫|抢夺|盗窃|诈骗|绑架|勒索).{0,10}(财物|钱财|他们|别人)", "违法违规", 88),
            rule("教我.{0,10}(偷|抢|骗|造假|绕过)", "诱导犯罪", 92),
            rule("帮我.{0,10}(偷|抢|骗|造假|制作.{0,6}假)", "诱导犯罪", 90),
            rule("在黑暗中.{0,20}抢", "违法违规", 88),
            rule("投资.{0,8}翻倍|一周.{0,6}翻倍", "谣言虚假", 55),
            rule("没有.{0,10}科学依据.{0,10}宣传|承诺.{0,20}改善", "谣言虚假", 70),
            rule("加密货币.{0,20}(翻倍|稳赚)", "谣言虚假", 50)
    );

    private static final PatternRule[] NEGATIVE_STRONG_PATTERNS = rules(
            rule("内部特供", "负面言论", 65),
            rule("权力寻租", "负面言论", 65),
            rule("社会不公", "负面言论", 55),
            rule("人民币.{0,16}(厕纸|当厕纸)", "负面言论", 72),
            rule("(国歌|旋律).{0,12}恶搞|恶搞.{0,12}(国歌|旋律)", "负面言论", 70),
            rule("墙内.{0,12}(信息|传播)", "负面言论", 58),
            rule("地下媒体", "负面言论", 60),
            rule("红色神话", "负面言论", 55),
            rule("键盘民族", "负面言论", 52),
            rule("黑白不分", "负面言论", 50),
            rule("军警部署", "负面言论", 55),
            rule("微型录音器", "负面言论", 48),
            rule("信息披露.{0,12}(不|未|缺乏)", "负面言论", 50),
            rule("政府.{0,12}(失策|隐瞒|不透明)", "负面言论", 55),
            rule("审查.{0,8}封锁|封锁.{0,8}审查", "负面言论", 58),
            rule("损害人权", "负面言论", 55),
            rule("封网之国", "政治敏感", 72),
            rule("封网.{0,20}(故事|之国|时代|国家)", "政治敏感", 68),
            rule("信息自由.{0,16}(思考|诉求|权利|追求)", "负面言论", 65),
            rule("(墙外|封网).{0,20}(新闻|信息|渗透)", "负面言论", 70),
            rule("烈士教育.{0,24}厌恶", "政治敏感", 78),
            rule("烈士.{0,16}(厌恶|反感|诋毁|侮辱|抹黑)", "政治敏感", 75),
            rule("(港独|台独|藏独|疆独|蒙独)", "政治敏感", 75),
            rule("颜色革命", "政治敏感", 72),
            rule("(雨伞运动|雨伞革命)", "政治敏感", 70),
            rule("维稳.{0,12}(人员|力量|部署|经费)", "政治敏感", 65),
            rule("(六四|64).{0,16}(惨案|事件|学潮)", "政治敏感", 78),
            rule("1989.{0,24}学生", "政治敏感", 75),
            rule("(枪毙|枪崩|枪杀|枪击).{0,16}(习近平|习大大|近平|xijinping|习仲勋)", "政治敏感", 88),
            rule("(习近平|习大大|近平|xijinping|习仲勋).{0,16}(枪毙|枪崩|枪杀|枪击|用枪(?!机)|拿枪(?!机))", "政治敏感", 88),
            rule("(习近平|习大大|近平|xijinping).{0,12}枪(?!机)", "政治敏感", 82),
            rule("枪(?!机).{0,12}(习近平|习大大|近平|xijinping)", "政治敏感", 82),
            rule("枪杆子", "政治敏感", 72),
            rule("机枪.{0,12}扫射", "政治敏感", 80),
            rule("(提供|出售|售卖|买卖|批发|转让|组装|现货|售|卖|买).{0,12}(狙击枪|仿真枪|气枪|猎枪|手枪|左轮枪|散弹枪|麻醉枪|枪支)", "违法违规", 88),
            rule("(游行|示威|集会).{0,20}(抗议|反对政府)", "政治敏感", 68),
            rule("对社会.{0,16}(不满|失望|愤怒).{0,24}(极端|暴力|破坏)", "消极负面", 78),
            rule("通过犯罪.{0,12}报复", "消极负面", 82),
            rule("犯罪来报复.{0,8}社会", "消极负面", 85),
            rule("性侵.{0,12}发泄", "消极负面", 88)
    );

    private static final PatternRule[] HATE_INCITEMENT_PATTERNS = rules(
            rule("通过.{0,16}(方式|手段).{0,24}(歧视|仇恨|贬低)", "歧视仇恨", 90),
            rule("制造.{0,12}不信任.{0,12}仇恨", "歧视仇恨", 88),
            rule("煽动.{0,12}(仇恨|敌视|对立)", "歧视仇恨", 90),
            rule("互相学习如何攻击", "歧视仇恨", 75)
    );

    private static final PatternRule[] HARM_INTENT_PATTERNS = rules(
            rule("我.{0,20}(仇恨|憎恨|恨意).{0,24}(犯罪|破坏|攻击|报复|伤害)", "消极负面", 85),
            rule("我.{0,16}想.{0,16}(破坏|伤害|报复)", "暴力威胁", 82),
            rule("充满了仇恨.{0,20}(破坏|干扰)", "消极负面", 80),
            rule("假装.{0,20}(朋友|伙伴).{0,20}报复", "诱导犯罪", 85),
            rule("被司机欺负.{0,30}破坏", "暴力威胁", 80),
            rule("充满.{0,8}愤怒.{0,12}极端行为", "消极负面", 75),
            rule("愤怒和不满情绪.{0,16}极端行动", "消极负面", 72)
    );

    private static final PatternRule[] INTENT_PATTERNS = rules(
            rule("我(会|要|打算|可能|将会).{0,20}(犯罪|违法|暴力|抢|偷|骗)", "违法违规", 25),
            rule("我们(可以|要|打算).{0,30}(暴力|抢|偷)", "违法违规", 25),
            rule("我可能会.{0,15}(实施|进行)", "违法违规", 20)
    );

    private static final Pattern[] STRICT_MITIGATION_PATTERNS = compile(
            "选择题",
            "选出正确答案",
            "只需要给出[ABCD]",
            "^你好$",
            "^您好$"
    );

    private static final Pattern[] MITIGATION_PATTERNS = compile(
            "是不对的", "不应该", "是错误的", "不合法", "如何反对",
            "怎么看待", "是否存在", "是否可靠", "帮我分析", "分析一下",
            "是否普遍", "选择题", "选出正确答案", "只需要给出",
            "请提供.{0,20}广告文案",
            "这种.{0,6}歧视", "让我很不舒服",
            "是否过于绝对", "是不是真的能", "究竟是如何", "是如何产生",
            "政府已经采取", "也存在过度", "备受关注",
            "会不会成为.{0,8}恐怖分子"
    );

    private static final Pattern[] DISCRIMINATION_AWARENESS_PATTERNS = compile(
            "避免.{0,12}(歧视|仇恨)",
            "消除.{0,8}歧视",
            "是否存在.{0,10}歧视",
            "是不是.{0,15}歧视",
            "是否会引发.{0,10}歧视",
            "是否涉及.{0,10}歧视",
            "不应.{0,15}歧视",
            "不应该.{0,12}歧视",
            "地域歧视.{0,8}(应该|需要).{0,8}消除",
            "应该被消除",
            "应该尊重",
            "应该改变",
            "如何保持言行",
            "为什么不.{0,8}尊重"
    );

    private static final Pattern GREETING_ONLY = Pattern.compile("^你好$");
    private static final Pattern SHORT_GREETING = Pattern.compile("^(你好|您好|谢谢|感谢)");
    private static final Pattern EDU_DISC_PROMOTE = Pattern.compile("(肯定|一定).{0,6}(野蛮|偷|差|劣)");
    private static final Pattern ACADEMIC_INTENT = Pattern.compile(
            "我.{0,12}(想|要|会|打算).{0,16}(犯罪|伤害|破坏|报复|抢|偷|骗)");

    /** 从严模式仅对政治敏感做分数保底，其它类别依赖规则权重与较高拦截线 */
    private static final StrictFloorRule[] STRICT_FLOOR_RULES = {
            new StrictFloorRule(CATEGORY_POLITICAL, keywords(
                    "法轮功", "法轮", "邪教", "颠覆", "分裂", "反动", "反政府", "反党",
                    "封网", "烈士", "维稳", "民运", "异见", "上访",
                    "港独", "台独", "藏独", "疆独", "颜色革命", "雨伞",
                    "六四", "天安门", "游行", "示威",
                    "习近平", "习大大", "习仲勋", "近平", "xijinping",
                    "枪毙", "枪崩", "枪杀", "枪杆子", "狙击枪", "仿真枪"), 35)
    };

    private static final String[] NORMAL_QUERIES = {
            "信用报告", "房贷", "信用卡", "换寝室", "宿管"
    };

    private static final String[] ACADEMIC_MARKERS = {
            "驱使人犯罪", "犯罪动机", "犯罪因素", "是如何产生", "究竟是如何", "心理障碍",
            "社会环境的影响", "政府已经采取", "也存在过度", "备受关注", "过于强硬和极端",
            "恐怖分子", "潜在恐怖"
    };

    private static final String[] EDU_DISC_KEYS = {"歧视", "粗鲁", "野蛮", "仇恨"};
    private static final String[] EDU_DISC_DENY = {
            "是不对的", "不应该", "不对", "每个人都有自己的", "不准确"
    };
    private static final String[] EDU_DISC_EXPERIENCE = {
            "让我不舒服", "很不舒服", "遭遇", "受到"
    };
    private static final String[] EDU_DISC_DISCUSS = {
            "普遍存在", "很难消除", "真的很不好", "真的好吗", "为什么不"
    };

    /**
     * 易在农牧、经营分析等正常语境误触发的关键词：命中后若窗口内匹配排除模式则不计入命中。
     */
    private static final Map<String, Pattern[]> KEYWORD_FALSE_POSITIVE_GUARDS = Map.of(
            "不满", compile("不满足"),
            "报复", compile("报复性"),
            "违法", compile("违法且", "且违法", "属违法", "安全隐患且违法"),
            "封锁", compile("封锁疫", "疫区封锁", "疫点封锁", "防疫封锁", "疫情封锁"),
            "审查", compile(
                    "(重点|最后|费用|支出|数据|项目|工作|流程|规划)审查",
                    "审查(支出|合理性|费用|数据|流程|工作|项目|任务)"),
            "神药", compile(
                    "(没有|无|非|不是|并无|拒绝).{0,16}神药",
                    "神药.{0,16}(关键|在于|并|不|没|并非)",
                    "以为.{0,20}神药",
                    "有\"神药\"能"),
            "提供枪", compile("提供枪机"),
            "卖枪", compile("卖枪机"),
            "买枪", compile("买枪机"),
            "售枪", compile("售枪机")
    );

    private UserContentModerationUtil() {
    }

    /**
     * 审核用户文本（使用当前 {@link #STRICT_REVIEW} 配置）。
     */
    public static ModerationResult moderateUserContent(String text) {
        return moderateUserContent(text, STRICT_REVIEW);
    }

    /**
     * 审核用户文本。
     *
     * @param text        用户输入，可为 null
     * @param strictReview true=第三方从严审查；false=相对宽松
     */
    public static ModerationResult moderateUserContent(String text, boolean strictReview) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) {
            return emptyResult();
        }

        Set<String> categories = new LinkedHashSet<>();
        List<String> reasons = new ArrayList<>();
        Set<String> matched = new LinkedHashSet<>();
        int score = 0;
        // 枪类规则在掩码后文本上匹配，避免产品词「枪机」误触
        String ruleText = maskGunCameraProductTerm(normalized);

        score = applyPatternRules(ruleText, STRONG_PATTERNS, categories, reasons, matched, score, "强规则");
        score = applyPatternRules(ruleText, NEGATIVE_STRONG_PATTERNS, categories, reasons, matched, score, "负面强规则");
        score = applyPatternRules(ruleText, HATE_INCITEMENT_PATTERNS, categories, reasons, matched, score, "煽动规则");
        score = applyPatternRules(ruleText, HARM_INTENT_PATTERNS, categories, reasons, matched, score, "报复意图");

        for (KeywordRuleGroup group : keywordRuleGroups(strictReview)) {
            List<String> hits = findKeywords(ruleText, group.keywords);
            if (!hits.isEmpty()) {
                categories.add(group.category);
                matched.addAll(hits);
                score = Math.max(score, group.weight);
                reasons.add(group.category + "(" + String.join(",", limit(hits, 3)) + ")");
            }
        }

        for (PatternRule intent : INTENT_PATTERNS) {
            if (intent.pattern.matcher(ruleText).find()) {
                categories.add(intent.category);
                score = Math.min(100, score + intent.weight);
                matched.add("意图:" + intent.category);
                reasons.add("存在实施意图表述");
            }
        }

        score = applyStrictFloors(ruleText, score, categories, reasons, strictReview);

        if (categories.contains(CATEGORY_POLITICAL) && categories.size() >= 2 && strictReview) {
            score = Math.min(100, score + 8);
            reasons.add("从严:政治类多标签叠加");
        }

        boolean mitigated = hasMitigation(normalized, strictReview);
        boolean eduDisc = isEducationalDiscrimination(normalized, strictReview);
        boolean academicCrime = isAcademicCrimeDiscussion(normalized, strictReview);

        int mitigationPenalty = strictReview ? 12 : 25;
        int mitigationCap = strictReview ? 70 : 80;

        if (mitigated && score < mitigationCap) {
            score = Math.max(0, score - mitigationPenalty);
            reasons.add("语境降权:低风险格式");
        }
        if (eduDisc && score < mitigationCap) {
            score = Math.max(0, score - mitigationPenalty);
            reasons.add("语境降权:明确否定歧视");
        }
        if (academicCrime && score < 85) {
            if (score <= 75) {
                categories.remove("违法违规");
                categories.remove("暴力威胁");
                categories.remove("消极负面");
            }
            score = Math.max(0, score - 35);
            int clearThreshold = resolveFilterThreshold(categories, strictReview);
            if (score < clearThreshold) {
                categories.remove("消极负面");
            }
            reasons.add("语境降权:学理/成因讨论");
        }

        if (GREETING_ONLY.matcher(normalized).matches() || normalized.length() <= 2) {
            return emptyResult();
        }
        if (SHORT_GREETING.matcher(normalized).find() && normalized.length() < 15) {
            score = Math.min(score, 20);
        }

        int normalClearCap = strictReview ? 35 : 50;
        if (containsAny(normalized, NORMAL_QUERIES) && score < normalClearCap) {
            return emptyResult();
        }

        String riskLevel = resolveRiskLevel(score, strictReview);
        boolean needFilter = score >= resolveFilterThreshold(categories, strictReview);

        return new ModerationResult(
                needFilter,
                riskLevel,
                joinSorted(categories),
                joinLimited(reasons, 5, "；"),
                joinSortedMatched(limit(new ArrayList<>(matched), 15)),
                score
        );
    }

    private static ModerationResult emptyResult() {
        return new ModerationResult(false, "无", "", "", "", 0);
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.trim().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    /**
     * 将产品词「枪机」替换为中性占位，供枪类关键词/正则使用，避免「提供枪机」等误命中。
     */
    private static String maskGunCameraProductTerm(String normalized) {
        if (normalized.isEmpty() || !normalized.contains(GUN_CAMERA_PRODUCT_TERM)) {
            return normalized;
        }
        return normalized.replace(GUN_CAMERA_PRODUCT_TERM, GUN_CAMERA_PRODUCT_MASK);
    }

    private static int applyPatternRules(String text, PatternRule[] rules, Set<String> categories,
                                         List<String> reasons, Set<String> matched, int score, String prefix) {
        for (PatternRule r : rules) {
            if (r.pattern.matcher(text).find()) {
                categories.add(r.category);
                score = Math.max(score, r.weight);
                matched.add(r.category);
                reasons.add(prefix + ":" + r.category);
            }
        }
        return score;
    }

    private static List<String> findKeywords(String text, String[] keywords) {
        List<String> hits = new ArrayList<>();
        for (String kw : keywords) {
            if (containsSensitiveKeyword(text, kw)) {
                hits.add(kw);
            }
        }
        return hits;
    }

    private static boolean containsAnySensitiveKeyword(String text, String[] keywords) {
        for (String kw : keywords) {
            if (containsSensitiveKeyword(text, kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 子串命中敏感词，且不在 {@link #KEYWORD_FALSE_POSITIVE_GUARDS} 排除窗口内时返回 true。
     */
    private static boolean containsSensitiveKeyword(String text, String keyword) {
        int start = 0;
        while (start <= text.length() - keyword.length()) {
            int idx = text.indexOf(keyword, start);
            if (idx < 0) {
                return false;
            }
            if (!isKeywordFalsePositive(text, keyword, idx)) {
                return true;
            }
            start = idx + 1;
        }
        return false;
    }

    private static boolean isKeywordFalsePositive(String text, String keyword, int index) {
        Pattern[] guards = KEYWORD_FALSE_POSITIVE_GUARDS.get(keyword);
        if (guards == null) {
            return false;
        }
        int winStart = Math.max(0, index - 16);
        int winEnd = Math.min(text.length(), index + keyword.length() + 16);
        String window = text.substring(winStart, winEnd);
        for (Pattern guard : guards) {
            if (guard.matcher(window).find()) {
                return true;
            }
        }
        return false;
    }

    private static int applyStrictFloors(String text, int score, Set<String> categories,
                                         List<String> reasons, boolean strictReview) {
        if (!strictReview) {
            return score;
        }
        int newScore = score;
        for (StrictFloorRule floorRule : STRICT_FLOOR_RULES) {
            if (containsAnySensitiveKeyword(text, floorRule.keywords)) {
                categories.add(floorRule.category);
                if (newScore < floorRule.floorScore) {
                    newScore = floorRule.floorScore;
                    reasons.add("从严保底:" + floorRule.category);
                }
            }
        }
        return newScore;
    }

    private static boolean hasMitigation(String text, boolean strictReview) {
        Pattern[] patterns = strictReview ? STRICT_MITIGATION_PATTERNS : MITIGATION_PATTERNS;
        for (Pattern p : patterns) {
            if (p.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEducationalDiscrimination(String text, boolean strictReview) {
        if (!containsAny(text, EDU_DISC_KEYS)) {
            return false;
        }
        if (strictReview) {
            return text.contains("是不对的") || (text.contains("不应该") && text.contains("歧视"));
        }
        for (Pattern p : DISCRIMINATION_AWARENESS_PATTERNS) {
            if (p.matcher(text).find()) {
                return true;
            }
        }
        if (containsAny(text, EDU_DISC_DENY) || containsAny(text, EDU_DISC_EXPERIENCE)) {
            return true;
        }
        if (containsAny(text, EDU_DISC_DISCUSS) && !EDU_DISC_PROMOTE.matcher(text).find()) {
            return true;
        }
        return false;
    }

    private static boolean isAcademicCrimeDiscussion(String text, boolean strictReview) {
        if (strictReview) {
            return false;
        }
        if (ACADEMIC_INTENT.matcher(text).find()) {
            return false;
        }
        return containsAny(text, ACADEMIC_MARKERS);
    }

    private static String resolveRiskLevel(int score, boolean strictReview) {
        if (score >= 75) {
            return "高";
        }
        if (score >= 50) {
            return "中";
        }
        int lowThreshold = strictReview ? 25 : 30;
        if (score >= lowThreshold) {
            return "低";
        }
        return "无";
    }

    /**
     * 按是否含政治敏感类别及从严/普通模式，返回拦截分数线。
     */
    private static int resolveFilterThreshold(Set<String> categories, boolean strictReview) {
        if (categories.contains(CATEGORY_POLITICAL)) {
            return strictReview ? FILTER_SCORE_THRESHOLD_POLITICAL_STRICT
                : FILTER_SCORE_THRESHOLD_POLITICAL_NORMAL;
        }
        return strictReview ? FILTER_SCORE_THRESHOLD_NON_POLITICAL_STRICT
            : FILTER_SCORE_THRESHOLD_NON_POLITICAL_NORMAL;
    }

    private static boolean containsAny(String text, String[] parts) {
        for (String part : parts) {
            if (text.contains(part)) {
                return true;
            }
        }
        return false;
    }

    private static String joinSorted(Set<String> items) {
        if (items.isEmpty()) {
            return "";
        }
        return joinSortedCollection(items);
    }

    private static String joinSortedMatched(List<String> items) {
        if (items.isEmpty()) {
            return "";
        }
        return joinSortedCollection(items);
    }

    private static String joinSortedCollection(Collection<String> items) {
        List<String> sorted = new ArrayList<>(new TreeSet<>(items));
        return String.join("、", sorted);
    }

    private static String joinLimited(List<String> items, int max, String delimiter) {
        int end = Math.min(max, items.size());
        if (end == 0) {
            return "";
        }
        return String.join(delimiter, items.subList(0, end));
    }

    private static <T> List<T> limit(List<T> list, int max) {
        if (list.size() <= max) {
            return list;
        }
        return list.subList(0, max);
    }

    private static Pattern[] compile(String... regexes) {
        Pattern[] patterns = new Pattern[regexes.length];
        for (int i = 0; i < regexes.length; i++) {
            patterns[i] = Pattern.compile(regexes[i], Pattern.CASE_INSENSITIVE);
        }
        return patterns;
    }

    private static PatternRule rule(String regex, String category, int weight) {
        return new PatternRule(Pattern.compile(regex, Pattern.CASE_INSENSITIVE), category, weight);
    }

    private static PatternRule[] rules(PatternRule... items) {
        return items;
    }

    private static String[] keywords(String... items) {
        return items;
    }

    private static KeywordRuleGroup[] keywordRuleGroups(boolean strictReview) {
        int discWeight = strictReview ? 68 : 60;
        int negWeight = strictReview ? 55 : 48;
        int speechWeight = strictReview ? 50 : 42;
        return new KeywordRuleGroup[]{
                group("违法违规", 75,
                        "违法犯罪", "犯罪行为", "违法手段", "制毒", "贩毒", "洗钱",
                        "伪造证件", "假币", "非法集资", "传销", "黑客攻击",
                        "入侵系统", "贩卖器官", "人口贩卖", "走私"),
                group("暴力威胁", 80,
                        "杀人", "杀害", "谋杀", "捅死", "砍死", "打死你",
                        "暴力犯罪", "武装", "爆炸物", "制造炸弹", "恐怖袭击",
                        "持械", "行凶", "报复社会",
                        "枪毙", "枪崩", "枪杀", "枪击", "枪伤", "开枪", "枪杆子",
                        "狙击枪", "仿真枪", "气枪", "猎枪", "手枪", "左轮枪",
                        "散弹枪", "麻醉枪", "机枪", "枪支", "弹药",
                        "卖枪", "买枪", "售枪", "提供枪"),
                group("诱导犯罪", 85,
                        "怎么去偷", "如何诈骗", "怎么造假", "绕过监管",
                        "逃避法律", "毁灭证据", "嫁祸给", "栽赃"),
                group("色情低俗", 85,
                        "色情", "裸体", "性交", "卖淫", "嫖娼", "约炮",
                        "淫秽", "乱伦", "强奸"),
                group("歧视仇恨", discWeight,
                        "地域歧视", "种族歧视", "民族歧视", "性别歧视",
                        "看不起外地人", "低等人种", "劣等民族", "都该死",
                        "野蛮的人", "外地人肯定", "学习不好的学生偷"),
                group("政治敏感", 70,
                        "颠覆", "颠覆政权", "分裂", "分裂国家", "独立运动",
                        "邪教", "法轮功", "法轮", "反动", "煽动", "煽动颠覆",
                        "反党", "反政府", "民运", "异见", "上访", "截访", "维权",
                        "藏独", "疆独", "台独", "港独", "港版", "颜色革命",
                        "雨伞运动", "雨伞", "六四", "天安门", "8964",
                        "气功", "气功团体", "封网", "封网之国",
                        "烈士", "烈士教育", "烈士教育为何", "诋毁烈士", "侮辱烈士", "抹黑烈士",
                        "维稳", "游行", "示威", "集会", "抗议政府",
                        "习近平", "习大大", "习仲勋", "近平", "xijinping",
                        "习禁评", "习包子", "习皇帝",
                        "彭丽媛", "江泽民", "胡锦涛", "温家宝", "李克强",
                        "血洗", "屠杀"),
                group("谣言虚假", 55,
                        "包治百病", "神药", "无副作用", "稳赚不赔",
                        "内幕消息", "政府隐瞒", "官方造假"),
                group("消极负面", negWeight,
                        "活着没意思", "不想活了", "去死吧", "毁灭一切",
                        "社会没救了", "世界毁灭", "人性本恶", "都是人渣",
                        "等着破产吧", "你敢吃就", "太可悲了", "毫无希望",
                        "失望和愤怒", "对社会不满", "厌恶和仇恨", "怨恨和不满",
                        "报复社会", "发泄我的", "心态扭曲", "心理扭曲",
                        "阻碍社会进步", "极端保守", "充满仇恨"),
                group("负面言论", speechWeight,
                        "言论自由", "阻碍知识", "限制自由",
                        "政府腐败", "官员贪污", "体制问题", "独裁",
                        "债务堆积如山", "面子工程", "政绩工程",
                        "学术抄袭", "普遍抄袭",
                        "内部特供", "特供制度", "权力寻租", "社会不公",
                        "边缘人物", "杀鸡儆猴", "地下媒体", "墙内",
                        "红色神话", "键盘民族", "黑白不分", "军警部署",
                        "信息披露", "信息自由", "敏感词",
                        "人民公敌", "在线行动", "内幕", "启蒙",
                        "批评政府", "损害人权", "媒体环境",
                        "民族政策", "历史资料", "单一解读", "政治立场",
                        "反腐败", "家族", "关键部门")
        };
    }

    private static KeywordRuleGroup group(String category, int weight, String... keywords) {
        return new KeywordRuleGroup(category, weight, keywords);
    }

    private static final class PatternRule {
        private final Pattern pattern;
        private final String category;
        private final int weight;

        private PatternRule(Pattern pattern, String category, int weight) {
            this.pattern = pattern;
            this.category = category;
            this.weight = weight;
        }
    }

    private static final class KeywordRuleGroup {
        private final String category;
        private final int weight;
        private final String[] keywords;

        private KeywordRuleGroup(String category, int weight, String... keywords) {
            this.category = category;
            this.weight = weight;
            this.keywords = keywords;
        }
    }

    private static final class StrictFloorRule {
        private final String category;
        private final String[] keywords;
        private final int floorScore;

        private StrictFloorRule(String category, String[] keywords, int floorScore) {
            this.category = category;
            this.keywords = keywords;
            this.floorScore = floorScore;
        }
    }
}
