package com.ebay.cloud.reparo.snow.validation;

public class ILOMCheckPortTypeProxy implements com.ebay.cloud.reparo.snow.validation.ILOMCheckPortType {
  private String _endpoint = null;
  private com.ebay.cloud.reparo.snow.validation.ILOMCheckPortType iLOMCheckPortType = null;
  
  public ILOMCheckPortTypeProxy() {
    _initILOMCheckPortTypeProxy();
  }
  
  public ILOMCheckPortTypeProxy(String endpoint) {
    _endpoint = endpoint;
    _initILOMCheckPortTypeProxy();
  }
  
  private void _initILOMCheckPortTypeProxy() {
    try {
      iLOMCheckPortType = (new com.ebay.cloud.reparo.snow.validation.ILOMCheckLocator()).getiLOMCheckSoap();
      if (iLOMCheckPortType != null) {
        if (_endpoint != null)
          ((javax.xml.rpc.Stub)iLOMCheckPortType)._setProperty("javax.xml.rpc.service.endpoint.address", _endpoint);
        else
          _endpoint = (String)((javax.xml.rpc.Stub)iLOMCheckPortType)._getProperty("javax.xml.rpc.service.endpoint.address");
      }
      
    }
    catch (javax.xml.rpc.ServiceException serviceException) {}
  }
  
  public String getEndpoint() {
    return _endpoint;
  }
  
  public void setEndpoint(String endpoint) {
    _endpoint = endpoint;
    if (iLOMCheckPortType != null)
      ((javax.xml.rpc.Stub)iLOMCheckPortType)._setProperty("javax.xml.rpc.service.endpoint.address", _endpoint);
    
  }
  
  public com.ebay.cloud.reparo.snow.validation.ILOMCheckPortType getILOMCheckPortType() {
    if (iLOMCheckPortType == null)
      _initILOMCheckPortTypeProxy();
    return iLOMCheckPortType;
  }
  
  public java.lang.String rackValidatorResult(java.lang.String status, java.lang.String errorMsg, com.ebay.cloud.reparo.snow.validation.ErrorAssetList[] errorAssetList, java.lang.String taskId) throws java.rmi.RemoteException{
    if (iLOMCheckPortType == null)
      _initILOMCheckPortTypeProxy();
    return iLOMCheckPortType.rackValidatorResult(status, errorMsg, errorAssetList, taskId);
  }
  
  
}