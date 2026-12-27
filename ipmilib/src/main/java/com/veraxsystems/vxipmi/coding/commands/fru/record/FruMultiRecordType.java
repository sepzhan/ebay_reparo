/*
 * FruMultiRecordType.java 
 * Created on 2011-08-16
 *
 * Copyright (c) Verax Systems 2011.
 * All rights reserved.
 *
 * This software is furnished under a license. Use, duplication,
 * disclosure and all other uses are restricted to the rights
 * specified in the written license agreement.
 */
package com.veraxsystems.vxipmi.coding.commands.fru.record;

/**
 * Identifies type of the information stored in FRU's MultiRecord Area entry.
 */
public enum FruMultiRecordType {
	PowerSupplyInformation(FruMultiRecordType.POWERSUPPLYINFORMATION),
	DcOutput(FruMultiRecordType.DCOUTPUT),
	OemRecord(FruMultiRecordType.OEMRECORD),
	DcLoad(FruMultiRecordType.DCLOAD),
	ManagementAccessRecord(FruMultiRecordType.MANAGEMENTACCESSRECORD),
	BaseCompatibilityRecord(FruMultiRecordType.BASECOMPATIBILITYRECORD),
	ExtendedCompatibilityRecord(FruMultiRecordType.EXTENDEDCOMPATIBILITYRECORD),
 ;
	private static final int POWERSUPPLYINFORMATION = 0;
	private static final int DCOUTPUT = 1;
	private static final int OEMRECORD = 192;
	private static final int DCLOAD = 2;
	private static final int MANAGEMENTACCESSRECORD = 3;
	private static final int BASECOMPATIBILITYRECORD = 4;
	private static final int EXTENDEDCOMPATIBILITYRECORD = 5;

	private int code;

	FruMultiRecordType(int code) {
		this.code = code;
	}

	public int getCode() {
		return code;
	}

	public static FruMultiRecordType parseInt(int value) {
		if (value >= OEMRECORD) {
			return OemRecord;
		}
		switch (value) {
		case POWERSUPPLYINFORMATION:
			return PowerSupplyInformation;
		case DCOUTPUT:
			return DcOutput;
		case DCLOAD:
			return DcLoad;
		case MANAGEMENTACCESSRECORD:
			return ManagementAccessRecord;
		case BASECOMPATIBILITYRECORD:
			return BaseCompatibilityRecord;
		case EXTENDEDCOMPATIBILITYRECORD:
			return ExtendedCompatibilityRecord;
		default:
			throw new IllegalArgumentException("Invalid value");
		}
	}
}