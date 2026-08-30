package com.nxin.chatbot.es.service.impl;

import static com.nxin.common.constants.Constants.ES_LABEL_HITS;
import static com.nxin.common.constants.Constants.ES_LABEL_SCORE;
import static com.nxin.common.constants.Constants.ES_LABEL_SOURCE;
import static com.nxin.chatbot.common.constants.ConstantConfig.THRESHOLD_VALUE;

import cn.afterturn.easypoi.excel.ExcelImportUtil;
import cn.afterturn.easypoi.excel.entity.ImportParams;
import cn.afterturn.easypoi.excel.entity.result.ExcelImportResult;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.JSONArray;
import com.google.common.collect.Lists;
import com.nxin.common.entity.SysResult;
import com.nxin.chatbot.common.elasticsearch.ElasticSearchUtil;
import com.nxin.chatbot.es.service.SysEsService;
import com.nxin.chatbot.es.vo.DocInfo;
import com.nxin.chatbot.es.vo.ImportDocVo;
import com.nxin.chatbot.es.vo.SearchResultVo;
import java.io.InputStream;
import java.util.List;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author slj
 * @date 2023/04/06 13:28
 **/
@Service
@Slf4j
public class SysEsServiceImpl implements SysEsService {

    private static final JSONObject REQUEST_FORMATS = ElasticSearchUtil.getInstance()
        .GetRequestFormats("json/CmsRecommend.json");

    @Resource
    private ElasticSearchUtil elasticSearchUtil;

    /**
     * 导入
     */
    @Override
    public SysResult<?> importDoc(MultipartFile file) throws Exception {
        ImportParams importParams = new ImportParams();
        InputStream inputStream = file.getInputStream();
        ExcelImportResult<ImportDocVo> result = ExcelImportUtil.importExcelMore(inputStream,
            ImportDocVo.class, importParams);
        if (CollectionUtils.isEmpty(result.getList())) {
            return SysResult.fail("数据为空！");
        }

        result.getList().forEach(doc -> {
            JSONObject postJson = new JSONObject();
            postJson.put("title", doc.getTitle());
            postJson.put("actionType", 1);
            postJson.put("id", doc.getId());
            postJson.put("content", JSONObject.toJSONString(new DocInfo().setId(doc.getId()).setAnswer(doc.getAnswer())));
            try {
                putDocInfoById(postJson);
            } catch (Exception e) {
                log.error("put es error", e);
            }
        });

        return SysResult.success(Boolean.TRUE);
    }

    public JSONObject putDocInfoById(JSONObject jsonObject) throws Exception {
        JSONObject requestFormat = JSON.parseObject(
            REQUEST_FORMATS.getJSONObject("putDocInfoById").toJSONString());
        String path = requestFormat.getString("path") + jsonObject.getInteger("id");
        //封装请求参数
        String responseStr = elasticSearchUtil.RequestSync(
            requestFormat.getString("method"),
            path,
            jsonObject.toString());
        //提取结果
        log.info("putPostInfoById() responseStr=" + responseStr);
        if (responseStr == null) {
            return null;
        }
        return JSON.parseObject(responseStr);
    }

    @Override
    public SysResult<?> searchByKeyword(String keyword, Integer pageNumber, Integer pageSize) throws Exception{
        JSONObject requestFormat = JSON.parseObject(
            REQUEST_FORMATS.getJSONObject("getApiListByTitle").toJSONString());
        JSONArray must = new JSONArray();
        JSONObject match = new JSONObject();
        JSONObject temp = new JSONObject();
        temp.put("title",keyword);
        match.put("match",temp);
        must.add(match);
        JSONObject content = requestFormat.getJSONObject("content");
        //分页条件
        content.put("from", (pageNumber - 1) * pageSize);
        content.put("size", pageSize);
        content.getJSONObject("query").getJSONObject("bool").put("must",must);
        String responseStr = elasticSearchUtil.RequestSync(
            requestFormat.getString("method"),
            requestFormat.getString("path"),
            content.toJSONString());
        log.info("es get by keyword return: {}", responseStr);
        //提取结果
        if(responseStr == null){
            // TODO（jinxl） 托底
            return SysResult.fail("未查询到结果");
        }
        JSONObject response = JSON.parseObject(responseStr);
        JSONObject hits = response.getJSONObject(ES_LABEL_HITS);
        List<SearchResultVo> exactList = Lists.newArrayListWithExpectedSize(1);
        List<SearchResultVo> resultList = Lists.newArrayListWithExpectedSize(pageSize);
        if (hits.getJSONArray(ES_LABEL_HITS).isEmpty()) {
            // TODO（jinxl） 托底
            return SysResult.fail("未搜索到相关内容");
        }
        for (Object hit : hits.getJSONArray(ES_LABEL_HITS)) {
            JSONObject json = ((JSONObject) hit).getJSONObject(ES_LABEL_SOURCE);
            SearchResultVo searchResultVo = JSON.toJavaObject(json, SearchResultVo.class);
            Double score = ((JSONObject) hit).getDouble(ES_LABEL_SCORE);
            // 判断 得分 如果大于等于阈值，则认为是最佳答案
            if (score >= THRESHOLD_VALUE && CollectionUtils.isEmpty(exactList)) {
                exactList.add(searchResultVo);
                break;
            }
            resultList.add(searchResultVo);
        }

        // 判断是否有准确的答案。
        if (!CollectionUtils.isEmpty(exactList)) {
            if (exactList.get(0).getActionType() == 1) {
                return SysResult.success(exactList.get(0).getContent().getAnswer());
            }
            //TODO 如果 actionType 是业务，则要请求业务提供的api
        }
        // 如果没准确答案，判断第一个
        if (resultList.get(0).getActionType() == 1) {
            return SysResult.success(resultList.get(0).getContent().getAnswer());
        }
        //TODO 如果 actionType 是业务，则要请求业务提供的api
        return SysResult.success(resultList);
    }
}
