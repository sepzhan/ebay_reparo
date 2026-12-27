package com.ebay.cloud.reparo.esams;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.apache.axis.encoding.Base64;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientException;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import com.ebay.cloud.reparo.workflow.engine.WorkflowEngineClient.NetworkResponse;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

// Reference: 
// https://wiki.vip.corp.ebay.com/display/PLATSEC/Official+User+Documentation+-+eSAMS
// https://wiki.vip.corp.ebay.com/display/PLATSEC/FAQ+-+eSAMs
// https://wiki.vip.corp.ebay.com/display/PLATSEC/How+to+make+SOAP+calls

public class EsamsRestClient {
	private RestTemplateService restTemplateService;

	private static String endpoint = PaasContext.getProperty("reparo.esams.endpoint");
	private static String identityFilePath = PaasContext.getProperty("reparo.esams.identity");

	private EsamsRestClient() {
		restTemplateService = new RestTemplateService();
	}

	private static class Instance {
		private static final EsamsRestClient INSTANCE = new EsamsRestClient();
	}

	public static EsamsRestClient instance() {
		return Instance.INSTANCE;
	}

	public EsamsResponse getNonKey(String channel) {
		if (StringUtils.isBlank(channel)) {
			return null;
		}

		StringBuffer requestBody = new StringBuffer();
		requestBody.append("<?xml version='1.0' encoding='utf-8'?>");
		requestBody.append(
				"<soapenv:Envelope xmlns:soapenv='http://schemas.xmlsoap.org/soap/envelope/' xmlns:ser='http://www.ebay.com/marketplace/eSAMS/v1/services'>");
		requestBody.append("<soapenv:Header/>");
		requestBody.append("<soapenv:Body>");
		requestBody.append("<ser:GenericKeyLocator>");
		requestBody.append("<channelName>");
		requestBody.append(channel);
		requestBody.append("</channelName>");
		requestBody.append("<channelVersion>-1</channelVersion>");
		requestBody.append("</ser:GenericKeyLocator>");
		requestBody.append("</soapenv:Body>");
		requestBody.append("</soapenv:Envelope>");

		NetworkResponse networkResponse = null;
		try {
			networkResponse = queryESAMS("getNonKey", requestBody.toString());
		} catch (Exception e) {
			return new EsamsResponse(EsamsResponse.ERROR_TYPE.HTTP_ERROR, e.getMessage());
		}

		if (networkResponse.getStatusCode() == HttpStatus.OK) {
			try {
				StringReader sr = new StringReader(networkResponse.getBodyAsString());
				InputSource is = new InputSource(sr);
				DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
				DocumentBuilder builder = factory.newDocumentBuilder();
				Document doc = builder.parse(is);

				Node body = findNode(doc.getDocumentElement(), "soapenv:Body");
				Node nonKeyHolder = findNode(body, "ns2:NonKeyHolder");
				if (nonKeyHolder != null) {
					// Succeed
					Node value = findNode(nonKeyHolder, "value");
					if (value != null) {
						return new EsamsResponse(value.getTextContent());
					}

					// Failure
					String ack = findNode(nonKeyHolder, "ns2:ack").getTextContent();
					Node errorMessage = findNode(nonKeyHolder, "ns2:errorMessage");
					Node error = findNode(errorMessage, "ns2:error");
					String message = findNode(error, "ns2:message").getTextContent();
					LOG.ERROR(this,
							"Failed to get nonkey: " + channel + ", ack: " + ack + ", errorMessage: " + message);

					EsamsResponse esamsResponse = new EsamsResponse();
					if (StringUtils.containsIgnoreCase(message, "Channel with requested version not found")) {
						esamsResponse.setErrorType(EsamsResponse.ERROR_TYPE.CHANNEL_WITH_REQUESTED_VERSION_NOT_FOUND);
					} else if (StringUtils.containsIgnoreCase(message, "not granted access to Channel")) {
						esamsResponse.setErrorType(EsamsResponse.ERROR_TYPE.NOT_GRANTED_ACCESS_TO_CHANNEL);
					} else if (StringUtils.containsIgnoreCase(message, "Channel not found")) {
						esamsResponse.setErrorType(EsamsResponse.ERROR_TYPE.CHANNEL_NOT_FOUND);
					} else {
						esamsResponse.setErrorType(EsamsResponse.ERROR_TYPE.UNKNOWN);
					}
					esamsResponse.setErrorMessage(message);
					return esamsResponse;
				}
				return new EsamsResponse(EsamsResponse.ERROR_TYPE.FAILED_TO_PARSE_RESPONSE,
						"Failed to parse nonkey: " + channel);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to get nonkey: " + channel);
				return new EsamsResponse(EsamsResponse.ERROR_TYPE.FAILED_TO_PARSE_RESPONSE, e.getMessage());
			}
		} else {
			return new EsamsResponse(EsamsResponse.ERROR_TYPE.HTTP_ERROR,
					networkResponse.getStatusCode() + ", " + networkResponse.getBodyAsString());
		}
	}

	private NetworkResponse queryESAMS(String operation, String requestBody) {
		try {
			if (StringUtils.isBlank(identityFilePath)) {
				throw new Exception("Esames Identity File not specified.");
			}

			String identities = FileUtils.readFileToString(new File(identityFilePath), null);
			String identityEncoded = Base64.encode(identities.getBytes());

			HttpHeaders headers = new HttpHeaders();
			headers.add("SOAPAction", operation);
			headers.add("X-EBAY-SOA-SERVICE-NAME", "EsamsService");
			headers.add("X-EBAY-DELIVERABLE-IDENTITY", identityEncoded);
			headers.add("Content-Type", "text/xml; charset=utf-8");
			headers.add("X-EBAY-SOA-OPERATION-NAME", operation);

			ResponseEntity<String> resp = restTemplateService.exchange(endpoint, HttpMethod.POST,
					new HttpEntity<String>(requestBody, headers), String.class);
			if (resp != null) {
				return new NetworkResponse(resp.getStatusCode(), resp.getBody());
			}
			return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR, "No response");
		} catch (RestClientException e) {
			LOG.ERROR(this, e, "Query esames failure: " + endpoint);
			throw e;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query esames failure: " + endpoint);
			return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
		}
	}

	private Node findNode(Node parent, String nodeName) {
		if (parent == null) {
			return null;
		}
		for (int i = 0; i < parent.getChildNodes().getLength(); i++) {
			Node child = parent.getChildNodes().item(i);
			if (StringUtils.equalsIgnoreCase(child.getNodeName(), nodeName)) {
				return child;
			}
		}
		return null;
	}
}
