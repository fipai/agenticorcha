package com.nxin.chatbot.common.config;

import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.job.ConsumeStageDetailJob;
import com.nxin.chatbot.job.DeleteOutOfDateHistoryJob;
import com.nxin.framework.job.client.IJob;
import com.nxin.framework.job.client.JobWorker;
import com.nxin.framework.job.client.RpcJobWorker;
import com.nxin.framework.job.codec.KryoCodec;
import com.nxin.framework.job.core.JobMessageRpcHelper;
import com.nxin.framework.job.core.ZkServiceRegister;
import jakarta.annotation.Resource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * @Classname JobConfig
 * @Description 定时任务配置类
 * @Date 2024/03/20 19:20:18
 * @Created by WenYongYuan
 */
@Configuration
public class JobConfig {


    @Resource
    private ConsumeStageDetailJob consumeStageDetailJob;
    @Resource
    private DeleteOutOfDateHistoryJob deleteOutOfDateHistoryJob;


    // ${}形式无法读取 原因需要进一步探索
    private static final String servers = ConfigService.getConfig("public").getProperty("zookeeper", null);
    private static final String port = ConfigService.getAppConfig().getProperty("rpc.port", null);

    @Bean(initMethod = "startUp", destroyMethod = "shutDown")
    public ZkServiceRegister serviceRegister() {
        return new ZkServiceRegister(servers, "job-center");
    }

    @Bean(initMethod = "startUp")
    public KryoCodec codec() {
        ArrayList<String> clss = new ArrayList<>();
        return new KryoCodec(clss, new ArrayList<>(), new ArrayList<>());
    }

    @Bean(initMethod = "startUp")
    public JobMessageRpcHelper rpcHelper(KryoCodec codec) {
        return new JobMessageRpcHelper(codec);
    }

    @Bean
    public JobWorker jobWorker(ZkServiceRegister serviceRegister, JobMessageRpcHelper rpcHelper) {
        int rpcPort = Integer.getInteger(port, 7732);
        int queueSize = 10;
        int workerThread = 10;
        int maxThread = 20;
        HashMap<String, IJob> hashMapOfJob = new HashMap<>();
        // 消费放在队列的大模型推送的日志详情
        hashMapOfJob.put("consumeStageDetailJob", consumeStageDetailJob);
        // 删除无用数据
        hashMapOfJob.put("deleteOutOfDateHistoryJob", deleteOutOfDateHistoryJob);
        return new JobWorker(rpcPort, queueSize, workerThread, maxThread, hashMapOfJob, serviceRegister, rpcHelper);
    }

    @Bean(initMethod = "startUp", destroyMethod = "shutDown")
    public RpcJobWorker rpcJobWorker(JobWorker jobWorker) {
        RpcJobWorker rpcJobWorker = new RpcJobWorker();
        rpcJobWorker.setJobWorker(jobWorker);
        rpcJobWorker.setPort(Integer.getInteger(port, 7732));
        return rpcJobWorker;
    }

}
