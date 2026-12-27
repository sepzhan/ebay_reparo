package com.ebay.cloud.reparo.db.mongo;

import org.mongodb.morphia.annotations.Embedded;

/**
 * This is an morphia/MONGO embedded data object. All subclasses should provide
 * implementations to 1. Returns an array of keys to extract the corresponding
 * values from the JSON JobInput 2. Populates/converts the JSON value to
 * appropriate fields that would facilitate search to MONGO
 * 
 */

@Embedded
public abstract class BaseJobInputDo {
	/**
	 * Returns an array of JSON input keys to be stored to MONGO
	 * 
	 * @return String[]
	 */
	public abstract String[] jobInputKeys();

	/**
	 * Inserts a JSON key/value pair to be stored to MONGO
	 * 
	 * @param jobInputKey
	 * @param value
	 */
	public abstract void insertInputField(String jobInputKey, Object value);

	/**
	 * Maps a raw JSON key string to the java field that was stored in MONGO
	 * e.g., a real JSON key can be "/srp/SRPAppService", and since this is not
	 * a valid java variable name, this method will map it to e.g. "appService"
	 * 
	 * @param rawKeyString
	 * @return String
	 */
	public abstract String mapInputKey(String rawKeyString);
}
