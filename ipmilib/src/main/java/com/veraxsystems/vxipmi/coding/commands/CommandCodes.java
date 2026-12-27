/*
 * CommandCodes.java 
 * Created on 2011-07-21
 *
 * Copyright (c) Verax Systems 2011.
 * All rights reserved.
 *
 * This software is furnished under a license. Use, duplication,
 * disclosure and all other uses are restricted to the rights
 * specified in the written license agreement.
 */
package com.veraxsystems.vxipmi.coding.commands;

import com.veraxsystems.vxipmi.common.TypeConverter;

/**
 * Contains command codes for IPMI commands Byte constants are encoded as pseudo
 * unsigned bytes. IpmiLanConstants doesn't use {@link TypeConverter} because
 * fields need to be runtime constants.
 * 
 * @see TypeConverter#byteToInt(byte)
 * @see TypeConverter#intToByte(int)
 * 
 */
public final class CommandCodes {

	/**
	 * An IPMI code for Get Chassis Status command
	 */
	public static final byte GetChassisStatus = 0x01;

	/**
	 * An IPMI code for Chassis Control command
	 */
	public static final byte ChassisControl = 0x02;

	/**
	 * An IPMI code for Get FRU Inventory Area Info command
	 */
	public static final byte GetFruInventoryAreaInfo = 0x10;

	/**
	 * An IPMI code for Read FRU Data command
	 */
	public static final byte ReadFruData = 0x11;

	/**
	 * An IPMI code for Get Device SDR Info command
	 */
	public static final byte GetSdrRepositoryInfo = 0x20;

	/**
	 * An IPMI code for Get Device SDR Info command
	 */
	public static final byte GetDeviceSdrInfo = 0x21;

	/**
	 * An IPMI code for Reserve SDR Repository command
	 */
	public static final byte ReserveSdrRepository = 0x22;

	/**
	 * An IPMI code for Get SDR command
	 */
	public static final byte GetSdr = 0x23;

	/**
	 * An IPMI code for Get Channel Authentication Capabilities command
	 */
	public static final byte GetChannelAuthenticationCapabilities = 0x38;

	public static final byte SetSessionPrivilegeLevel = 0x3B;
	
	/**
	 * An IPMI code for Get SEL Info command
	 */
	public static final byte GetSelInfo = 0x40;

	/**
	 * An IPMI code for Reserve SEL command
	 */
	public static final byte ReserveSel = 0x42;

	/**
	 * An IPMI code for Get SEL Entry command
	 */
	public static final byte GetSelEntry = 0x43;

	/**
	 * An IPMI code for Get Channel Cipher Suites command
	 */
	public static final byte GetChannelCipherSuites = 0x54;

	private CommandCodes() {
	}
}
