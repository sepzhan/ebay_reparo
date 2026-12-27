package com.ebay.cloud.reparo.multisku.validators;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.STATUS;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;

public class PayloadValidator extends Validator {

	@Override
	public STATUS validate(SKUReport report, Entity yamlEntity, Entity skuInfo,
			Entity odbattributes, Entity payloadattributes,
			final Entity m_status, boolean reportFault) {

		String skuName = skuInfo.getName();
		boolean matches = true;
		boolean memory = compareMemory(report, yamlEntity, odbattributes,
				payloadattributes, skuInfo, reportFault);
		boolean physicaDisk = comparePhysicalDisks(report, yamlEntity,
				odbattributes, payloadattributes, skuInfo, reportFault);
		boolean processor = compareProcessorCount(report, yamlEntity,
				odbattributes, payloadattributes, skuInfo, reportFault);
		boolean interfaceCount = true;
		if (!(StringUtils.equalsIgnoreCase(skuName, "P5G8-QCT-D52B-CFG") 
				|| StringUtils.equalsIgnoreCase(skuName, "P5G8-SMC-1029U-CFG") 
				|| StringUtils.equalsIgnoreCase(skuName, "ECP-HDD1-G9-SMC-PIO-520P-CFG"))) {
			interfaceCount = compareInterfaceCount(report, yamlEntity,
					odbattributes, payloadattributes, skuInfo, reportFault);
		} else {
			LOG.INFO(this, "Skipping interface count check for P5G8 or HDD1 skus.");
		}
		matches &= (memory & physicaDisk & processor & interfaceCount);
		LOG.DEBUG(
				this,
				String.format(
						"payload validator memory %s, physicalDisks %s, processor %s, Interface %s",
						memory, physicaDisk, processor, interfaceCount));

		if (!matches) {
			if (reportFault) {
				report.addFault(
						FaultReport.FAULT.PAYLOAD,
						"payload_failure",
						"Payload did not match with ODB/CMS data.",
						"Payload details(memory, disks, processor count, processor interface count did not match with ODB/CMS hardware model.");
			}
			return FaultReport.STATUS.DOWN;
		}
		return FaultReport.STATUS.OK;
	}

	private boolean comparePhysicalDisks(SKUReport report, Entity yamlEntity,
			Entity odbattr, Entity payloadattr, Entity skuInfo,
			boolean reportFault) {
		String wisbDiskCount = skuInfo
				.contains(StateConstants.PHYSICAL_DISCS_COUNT) ? skuInfo
				.get(StateConstants.PHYSICAL_DISCS_COUNT) : "";
		if (StringUtils.isBlank(wisbDiskCount)) {
			return true;
		}

		addAttributes(odbattr, "physicalDiscsCount",
				String.valueOf(wisbDiskCount));

		List<Map<String, String>> raidControllers = PayloadValidatorUtil
				.getRaidControllers(yamlEntity);
		int totalDiskCount = 0;
		int diskCountWithinRaid = 0;
		try {
			if (raidControllers.size() > 0) {
				for (int i = 1; i <= raidControllers.size(); i++) {
					String raidPhyDiskCount = yamlEntity.get(String.format(
							FactsEnum.RAIDCTRL_PD_COUNT.getKey(), i));
					try {
						diskCountWithinRaid += Integer
								.parseInt(raidPhyDiskCount);
					} catch (NumberFormatException e) {
						// do nothing
					}
				}

				if (yamlEntity.get(FactsEnum.Disk_count.getKey()) != null) {

					int diskCount = new Integer(
							yamlEntity.get(FactsEnum.Disk_count.getKey()))
							.intValue();
					int extDiskCount = diskCount - diskCountWithinRaid;
					if (extDiskCount > 0) {
						if (Integer.parseInt(wisbDiskCount) == (diskCountWithinRaid + extDiskCount)) {
							totalDiskCount = diskCountWithinRaid + extDiskCount;
						} else {
							totalDiskCount = diskCountWithinRaid;
						}
					} else {
						totalDiskCount = diskCountWithinRaid;
					}

				} else {
					totalDiskCount = diskCountWithinRaid;
				}
			} else {
				String diskCount = yamlEntity
						.get(FactsEnum.Disk_count.getKey());
				if (diskCount != null) {
					totalDiskCount = new Integer(diskCount).intValue();
				}
			}
			addAttributes(payloadattr, "physicalDiscsCount",
					String.valueOf(totalDiskCount));

			String[] wisbDiskCountList = wisbDiskCount.contains(",") ? wisbDiskCount
					.split(",") : new String[] { wisbDiskCount };
			for (String wDiskCount : wisbDiskCountList) {
				if (Integer.parseInt(wDiskCount) == totalDiskCount) {
					return true;
				}
			}
			if (reportFault) {
				String missedDisks = "";
				String existingDisks = "";
				try {					
					String payload = report.getPayload();
					Entity asset = report.getAsset();
					if (asset != null
							&& StringUtils.isNotBlank(asset.get("raidController"))) {
						String raidInfo = asset.get("raidController");
						JSONObject diskList = new JSONObject(raidInfo);
						int diskCount = StringUtils.countMatches(raidInfo, "_serial_number");
						
							if (StringUtils.isNotBlank(payload)) {
								ProcessPayload converter = new ProcessPayload(
										payload);															
								List<Map<String, String>> disks = converter.getRaidDisks();
								
								if (disks != null && disks.size() > 0) {									
									HashSet<String> keys = new HashSet<String>();									
									if(disks!=null && disks.size()>0) {				
										for (int j = 0; j < disks.size(); j++) {
											Map<String,String> m = disks.get(j);
											for(String key: m.keySet()) {
												if(StringUtils.containsIgnoreCase(key, "_serial_number")) {
													String device = key.substring(0, key.indexOf("_serial_number"));
													String serial = m.get(key);
													if (StringUtils.isNotBlank(serial)) {
														keys.add(serial);
														String model = m.get(device+"_model");
														existingDisks += ("device: "
																+ device + ", model: "
																+ model + ", serial: "
																+ serial + "; ");
													}
												}
											}
										}
									}
									
									if (keys.size() < diskCount) {
										try {
											JSONObject jb = diskList.getJSONObject("raidController1");
											if(jb!=null) {
												Iterator<String> itemIterator = jb.keys();
												while(itemIterator.hasNext()) {
													String key = itemIterator.next();					
													if(StringUtils.containsIgnoreCase(key, "_serial_number")) {
														String device = key.substring(0, key.indexOf("_serial_number"));
														String serial = (String)diskList.getJSONObject("raidController1").get(key);
														if (StringUtils.isNotBlank(serial)) {
															if(!keys.contains(serial)) {								
																missedDisks += ("device: "
																		+ device +", serial: "
																		+ serial + "; ");
															}
														}
													}
												}
											}
										}catch(Exception ignore) {}
									}
									
								} else {
									try {
										JSONObject jb = diskList.getJSONObject("raidController1");
										if(jb!=null) {
											Iterator<String> itemIterator = jb.keys();
											while(itemIterator.hasNext()) {
												String key = itemIterator.next();					
												if(StringUtils.containsIgnoreCase(key, "_serial_number")) {
													String device = key.substring(0, key.indexOf("_serial_number"));
													String serial = (String)diskList.getJSONObject("raidController1").get(key);
													if (StringUtils.isNotBlank(serial)) {																						
														missedDisks += ("device: "
																+ device +", serial: "
																+ serial + "; ");														
													}
												}
											}
										}
									}catch(Exception ignore) {}
								}

							}
						//}

					}else if (asset != null
							&& StringUtils.isNotBlank(asset.get("disk"))) {
						String diskInfo = asset.get("disk");
						JSONObject diskList = new JSONObject(diskInfo);
						int diskCount = Integer.parseInt(diskList
								.getString("diskCount"));
						//if (diskCount > 0) {
							if (StringUtils.isNotBlank(payload)) {
								ProcessPayload converter = new ProcessPayload(
										payload);
								List<Map<String, String>> disks = converter
										.getDisks();
								if (disks != null && disks.size() > 0) {
									
									HashSet<String> keys = new HashSet<String>();
									for (int j = 1; j <= disks.size(); j++) {
										Map<String, String> disk = disks
												.get(j - 1);
										String serial = disk.get("disk" + j
												+ "_serial");
										String device = disk.get("disk" + j
												+ "_device");
										String model = disk.get("disk" + j
												+ "_model");
										if (StringUtils.isNotBlank(serial)) {
											keys.add(serial);
											existingDisks += ("device: "
													+ device + ", model: "
													+ model + ", serial: "
													+ serial + "; ");
										}
									}
									
									if (disks.size() < diskCount) {
										for (int i = 1; i <= diskCount; i++) {
											JSONObject disk = diskList
													.getJSONObject("disk" + i);
											String serial = disk
													.getString("disk" + i
															+ "_serial");
											if (serial != null
													&& serial.length() >= 32) {
												serial += "(s/n may not correct)";
											}
											if (disk != null
													&& StringUtils
															.isNotBlank(serial)
													&& !keys.contains(disk
															.getString("disk"
																	+ i
																	+ "_serial"))) {
												missedDisks += ("device: "
														+ disk.getString("disk"
																+ i + "_device")
														+ ", serial: " + serial + "; ");
											}
										}
									} else {
										// no need to compare
									}
								} else {
									for (int i = 1; i <= diskCount; i++) {
										JSONObject disk = diskList
												.getJSONObject("disk" + i);
										String serial = disk.getString("disk"
												+ i + "_serial");
										if (serial != null
												&& serial.length() >= 32) {
											serial += "(s/n may not correct)";
										}
										if (disk != null
												&& StringUtils
														.isNotBlank(serial)) {
											missedDisks += ("device: "
													+ disk.getString("disk" + i
															+ "_device")
													+ ", serial: " + serial + "; ");
										}
									}
								}

							}
						//}

					}
				} catch (Exception ignore) {
				}

				
				report.addFault(
						FaultReport.FAULT.SKU,
						"payload_failure",
						"Payload totalDiskCount did not match with SKU data.",
						String.format(
								"The number of disks derived from the payload is %d and it does not "
										+ "match the value in the wisb model for the sku. The"
										+ " expected value is %s . Missed disk detected from CMS ["
										+ missedDisks
										+ "]"
										+ (StringUtils.isBlank(missedDisks) ? (". Onsite tech will need to use process of elimination to determine the missing disk(s) "
												+ "and comparing to the following which are currently seen in the server:[" + existingDisks+"]")
												: ""), totalDiskCount,
								wisbDiskCount));
			}

			return false;

		} catch (Exception ex) {
			LOG.ERROR(this,
					"Exception while trying to validate the PhysicalDisks "
							+ ex);
			report.addFault(FaultReport.FAULT.SKU, "payload_failure",
					"Exception while validating the PhysicalDisks.",
					"Exception while validating the PhysicalDisks.");
			return false;
		}

	}

	private boolean compareMemory(SKUReport report, Entity yamlEntity,
			Entity odbattr, Entity payloadattr, Entity skuInfo,
			boolean reportFault) {
		if (!skuInfo.contains(StateConstants.MEMORY_TOTAL)
				|| StringUtils
						.isBlank(skuInfo.get(StateConstants.MEMORY_TOTAL))) {
			return true;
		}
		try {
			if (StringUtils.isBlank(yamlEntity.get(FactsEnum.Memory.getKey()))) {
				if (reportFault) {
					report.addFault(FaultReport.FAULT.SKU, "payload_failure",
							"Payload doesnt have asset memory.",
							"Payload doesnt have asset memory.");
				}
				LOG.DEBUG(this, "Payload doesnt have asset memory");
				return false;
			}
			String memory_dimm_total = yamlEntity.get(StateConstants.MEMORY_DIMM_TOTAL);
			int memDimmTotal = 0;
			try {
				memDimmTotal = Integer.parseInt(memory_dimm_total);
			}catch(Exception ignore) {}
			
			String memory = skuInfo.get(StateConstants.MEMORY_TOTAL);
			int assetMemory = getNumericValue(yamlEntity.get(
					FactsEnum.Memory.getKey()).replaceAll("\\s", ""));
			if(memDimmTotal>0) {
				assetMemory = memDimmTotal;
			}
			String memoryList[] = memory.contains(",") ? memory.split(",")
					: new String[] { memory };

			addAttributes(payloadattr, "totalmemory",
					String.valueOf(assetMemory) + " GB");
			addAttributes(odbattr, "totalmemory", String.valueOf(memory));

			for (String wMemory : memoryList) {
				int wisbMemory = getNumericValue(wMemory.replaceAll("\\s|<br>",
						""));
				int fivePercentValue = Math.round(wisbMemory * 5 / 100); // Assets
																			// typically
																			// report
																			// less
																			// than
																			// wisb
																			// value
																			// possibly
																			// because
																			// of
																			// the
																			// 1024
																			// vs
																			// 1000
																			// blocks/sector
																			// discrepancy
				
				if(memDimmTotal>0) {
					fivePercentValue = 0;
				}else if(assetMemory>512) {
					fivePercentValue = Math.round(wisbMemory * 3 / 100);
				}
				//int missValue = Math.round(wisbMemory * 1 / 10000);
				LOG.DEBUG(
						this,
						String.format(
								"wisb min %s , wisb max %s ,is between  %s",
								(wisbMemory - fivePercentValue),
								(wisbMemory + fivePercentValue),
								((wisbMemory - fivePercentValue) <= assetMemory)
										&& (assetMemory <= (wisbMemory + fivePercentValue))));
				if (((wisbMemory - fivePercentValue) <= assetMemory)
						&& (assetMemory <= (wisbMemory + fivePercentValue))) {
					return true;
				}
			}
			if (reportFault) {
				report.addFault(
						FaultReport.FAULT.SKU,
						"payload_failure",
						"Payload doesnt have asset memory.",
						String.format(
								"The memory reported in the payload is %s and it does not match the value in the wisb model. The expected"
										+ " value is %s .", assetMemory, memory));
				LOG.DEBUG(
						this,
						String.format(
								"The memory reported in the payload is %s and it does not match the value in the wisb model. The expected"
										+ " value is %s .", assetMemory, memory));
			}
			return false;
		} catch (Exception ex) {
			LOG.ERROR(this, "Exception while trying to validate the memory "
					+ ex);
			report.addFault(FaultReport.FAULT.SKU, "payload_failure",
					"Exception while validating the memory.",
					"Exception while validating the memory.");
			return false;
		}

	}

	private boolean compareProcessorCount(SKUReport report, Entity yamlEntity,
			Entity odbattr, Entity payloadattr, Entity skuInfo,
			boolean reportFault) {
		if (!skuInfo.contains(StateConstants.PROCESSOR_COUNT)
				|| StringUtils.isBlank(skuInfo
						.get(StateConstants.PROCESSOR_COUNT))
				|| !skuInfo.contains(StateConstants.PHYSICAL_PROCESSOR_COUNT)
				|| StringUtils.isBlank(skuInfo
						.get(StateConstants.PHYSICAL_PROCESSOR_COUNT))) {
			return true;
		}

		try {
			if (StringUtils.isBlank(yamlEntity.get(FactsEnum.Processor_count
					.getKey()))
					|| StringUtils.isBlank(yamlEntity
							.get(FactsEnum.PhysicalProcessor_count.getKey()))) {
				report.addFault(
						FaultReport.FAULT.SKU,
						"payload_failure",
						"The payload does not contain either the physical processor count or processor count values.",
						"The payload does not contain either the physical processor count or processor count values.");
				return false;
			}

			Integer physicalProcCount = new Integer(
					yamlEntity.get(FactsEnum.PhysicalProcessor_count.getKey()));
			Integer processorCount = new Integer(
					yamlEntity.get(FactsEnum.Processor_count.getKey()));
			String wisbPhyProcCount = skuInfo
					.get(StateConstants.PHYSICAL_PROCESSOR_COUNT);
			String wisbProcCount = skuInfo.get(StateConstants.PROCESSOR_COUNT);

			addAttributes(odbattr, "physicalProcessorCount",
					String.valueOf(wisbPhyProcCount));
			addAttributes(odbattr, "processorCount",
					String.valueOf(wisbProcCount));
			addAttributes(payloadattr, "physicalProcessorCount",
					String.valueOf(physicalProcCount));
			addAttributes(payloadattr, "processorCount",
					String.valueOf(processorCount));

			if (physicalProcCount == null || processorCount == null) {
				if (reportFault) {
					report.addFault(
							FaultReport.FAULT.SKU,
							"payload_failure",
							"The payload does not contain either the physical processor count or processor count values.",
							"The payload does not contain either the physical processor count or processor count values.");
				}
				return false;
			}

			if (StringUtils
					.isBlank(skuInfo.get(StateConstants.PROCESSOR_COUNT))
					|| StringUtils.isBlank(skuInfo
							.get(StateConstants.PHYSICAL_PROCESSOR_COUNT))) {
				if (reportFault) {
					report.addFault(
							FaultReport.FAULT.SKU,
							"odb_failure",
							"The payload does not contain either the physical processor count or processor count values.",
							"The payload does not contain either the physical processor count or processor count values.");
				}
				return false;
			}
			boolean phyProcCountEqual = false;
			boolean procCount = false;

			String wPhyProcCountList[] = wisbPhyProcCount.contains(",") ? wisbPhyProcCount
					.split(",") : new String[] { wisbPhyProcCount };
			String wProcCountList[] = wisbProcCount.contains(",") ? wisbProcCount
					.split(",") : new String[] { wisbProcCount };

			for (String wPhyProcCount : wPhyProcCountList) {
				if (physicalProcCount.intValue() == Integer
						.valueOf(wPhyProcCount)) {
					phyProcCountEqual = true;
					break;
				}
			}

			for (String wProcCount : wProcCountList) {
				if (processorCount.intValue() == Integer.valueOf(wProcCount)) {
					procCount = true;
					break;
				}
			}

			if (phyProcCountEqual && procCount) {
				return true;
			} else {
				if (reportFault) {
					report.addFault(
							FaultReport.FAULT.SKU,
							"payload_failure",
							"The physical processor count and the processor count reported by the payload doesnt match with ODB/CMS.",
							String.format(
									"The physical processor count reported by the payload is %d and "
											+ "the processor count reported by the payload is %d and it"
											+ " does not match the values in the wisb model for the sku. The expected values "
											+ "are %s and %s .",
									physicalProcCount.intValue(),
									processorCount.intValue(),
									wisbPhyProcCount, wisbProcCount));
				}
				return false;
			}
		} catch (Exception ex) {
			LOG.ERROR(this,
					"Exception while trying to validate the ProcessorCount "
							+ ex);
			report.addFault(FaultReport.FAULT.SKU, "payload_failure",
					"Exception while validating the ProcessorCount.",
					"Exception while validating the ProcessorCount.");
			return false;
		}
	}

	private boolean compareInterfaceCount(SKUReport report, Entity yamlEntity,
			Entity odbattr, Entity payloadattr, Entity skuInfo,
			boolean reportFault) {

		String skuName = skuInfo.getName();
		String wisbNicCount = skuInfo.contains(StateConstants.NIC_COUNT) ? skuInfo
				.get(StateConstants.NIC_COUNT) : "";
		int nicCount = PayloadValidatorUtil.getInterfaces(yamlEntity).size();
		if (StringUtils.isBlank(wisbNicCount)) {
			return true; // Nothing to compare
		}
		try {
			String[] wisbNicsAllowed = wisbNicCount.contains(",") ? wisbNicCount
					.split(",") : new String[] { wisbNicCount };

			addAttributes(odbattr, "nicCount", String.valueOf(wisbNicCount));
			addAttributes(payloadattr, "nicCount", String.valueOf(nicCount));

			for (String wNic : wisbNicsAllowed) {
				if (StringUtils.equalsIgnoreCase(skuName, "ECP-GPU3-G9") || 
						StringUtils.equalsIgnoreCase(skuName, "ECP-GPU3N-G9") || 
						StringUtils.equalsIgnoreCase(skuName, "ECP_GPU4G10")) {
					if (nicCount == Integer.parseInt(wNic)) {
						return true;
					}
				} else {
					if (nicCount >= Integer.parseInt(wNic)) {
						return true;
					}
				}
			}
			if (reportFault) {
				report.addFault(
						FaultReport.FAULT.PAYLOAD,
						"payload_failure",
						"The nic count reported by the payload doesnt match with ODB/CMS.",
						String.format(
								"The interface count reported by the payload is %d and it does not match the count in "
										+ "the wisb model for sku. The minimum number of expected interfaces "
										+ "is %s .", nicCount, wisbNicCount));
			}

			return false;

		} catch (Exception ex) {
			LOG.ERROR(this,
					"Exception while trying to validate the InterfaceCount "
							+ ex);
			report.addFault(FaultReport.FAULT.SKU, "payload_failure",
					"Exception while validating the InterfaceCount.",
					"Exception while validating the InterfaceCount.");
			return false;
		}
	}

	public int getNumericValue(String memory) {
		Pattern wholeNumberPattern = Pattern.compile(REGEX_WHOLE_NUMBER);
		Matcher matcher = wholeNumberPattern.matcher(memory);
		if (matcher.matches()) {
			return new Integer(matcher.group(1));
		} else {
			Pattern decNumberPattern = Pattern.compile(REGEX_DECIMAL_NUMBER);
			matcher = decNumberPattern.matcher(memory);
			if (matcher.matches()) {
				String value = matcher.group(1);
				return Math.round(Float.parseFloat(value));
			} else {
				return 0;
			}
		}
	}

	public int getSpeedNumericValue(String speed) {
		Pattern wholeNumberPattern = Pattern.compile(REGEX_WHOLE_NUMBER_SPEED);
		Matcher matcher = wholeNumberPattern.matcher(speed);
		if (matcher.matches()) {
			return new Integer(matcher.group(1));
		} else {
			return 0;
		}
	}
}
