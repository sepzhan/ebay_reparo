/**
 * ILOMCheckPortType.java
 *
 * This file was auto-generated from WSDL
 * by the Apache Axis 1.4 Apr 22, 2006 (06:55:48 PDT) WSDL2Java emitter.
 */

package com.ebay.cloud.reparo.snow.validation;

public interface ILOMCheckPortType extends java.rmi.Remote {
    public java.lang.String rackValidatorResult(java.lang.String status, java.lang.String errorMsg, com.ebay.cloud.reparo.snow.validation.ErrorAssetList[] errorAssetList, java.lang.String taskId) throws java.rmi.RemoteException;
}
