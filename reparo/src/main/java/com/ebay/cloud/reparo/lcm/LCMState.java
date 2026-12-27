package com.ebay.cloud.reparo.lcm;

/***
 * Life Cycle State defined for Assets
 * @see {@link https://wiki.vip.corp.ebay.com/display/C3DEV/Asset%28HV%29+Life+Cycle+Management+Break+Down}
 * @author xiwhuang
 *
 */
public enum LCMState {
	NoAsset, NoManaged, New, Registered, Down, InRepair, Repaired, Unknown, Good, Error, DownGraded ;
	static public LCMState parse(String value){
		try{
			return LCMState.valueOf(value);
		}catch(Exception e){
			return Unknown;
		}
	}
	
}
