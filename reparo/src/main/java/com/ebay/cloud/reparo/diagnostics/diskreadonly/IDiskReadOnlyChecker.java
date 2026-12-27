package com.ebay.cloud.reparo.diagnostics.diskreadonly;
import java.util.Map;

public interface IDiskReadOnlyChecker {
	public Map<String,Boolean> isDiskWritable(String hostname);
}