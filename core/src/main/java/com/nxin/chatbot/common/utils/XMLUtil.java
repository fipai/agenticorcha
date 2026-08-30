package com.nxin.chatbot.common.utils;

import lombok.extern.slf4j.Slf4j;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import java.io.StringWriter;


@Slf4j
public class XMLUtil {

    public static String objToXml(Object obj, Boolean fragment) throws RuntimeException {
        StringWriter xml = new StringWriter();
        try {
            JAXBContext jaxbContext = JAXBContext.newInstance(obj.getClass());
            Marshaller marshaller = jaxbContext.createMarshaller();
            // //编码格式
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");
            // 是否格式化生成的xml
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            // 是否省略xml头声明信息
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, fragment);
            marshaller.marshal(obj, xml);
        } catch (JAXBException e) {
			log.warn("转换xml异常", e);
            throw new RuntimeException(e);
        }
        return xml.toString();
    }

}
