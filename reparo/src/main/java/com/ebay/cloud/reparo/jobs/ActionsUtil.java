package com.ebay.cloud.reparo.jobs;

import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONObject;

import java.util.Arrays;
import java.util.List;

/**
 * @author Aleksei Kornev
 */
public class ActionsUtil {

    public static final String ACTION_KEY = "action";
    public static final String CANCEL_ACTION = "Cancel";

    public static List<String> getActions(ExecutionStatus status) {
        switch (status) {
            case CANCELLED:
            case CANCEL_IN_PROGRESS:
            case COMPLETED:
            case FAILED:
                return Arrays.asList();
            default:
                return Arrays.asList(CANCEL_ACTION);
        }
    }

	public static JobStatus getStatusWithActions(JobStatus jobStatus) {
		List<String> actions = getActions(jobStatus.getExecutionStatus());
		ObjectNode jsonNode = JacksonUtil.readValue(jobStatus.getResult(), ObjectNode.class);
		if (jsonNode == null) {
			jsonNode = JsonNodeFactory.instance.objectNode();
		}

		String writtenActions = writeActions(actions);

		if (writtenActions != null) {
			jsonNode.put(ACTION_KEY, writtenActions);
		}

		jobStatus.setResult(jsonNode.toString());
		return jobStatus;
	}

    private static String writeActions(List<String> actions) {
        if(actions == null || actions.size() == 0) return null;

        StringBuffer buffer = new StringBuffer();

        for(String action : actions.subList(0, actions.size() -1)) {
            buffer.append(action);
            buffer.append(",");
        }

        buffer.append(actions.get(actions.size() -1));

        return buffer.toString();
    }
}
