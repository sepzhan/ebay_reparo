package com.ebay.cloud.reparo.lifemanagement;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail.Operation;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;



public class AssetLifeManager {
	private LifeService lifeService;

	
	private AssetLifeManager(){
		lifeService = new ManualLifeServiceImpl();
	}
	
	private static class InstanceHolder{
		private static AssetLifeManager instance = new AssetLifeManager();
	}
	
	public static AssetLifeManager getInstance(){
		return InstanceHolder.instance;
	}
	
	
	/**
	 * add life status after operation finish
	 * @param assetId
	 * @param operation
	 * @param lcmState
	 * @param success
	 * @param detail
	 */
	public boolean addLifeStatus(String assetId,String operation,Operation type, LCMState lcmState, Boolean success,String detail){
		try{
			List<LifeStatusDetail> list = lifeService.getLifeStatusRecord(assetId, true, null, null, null, null, null, null);
			if(list!=null && list.size()>0){
				LifeStatusDetail ld = list.get(0);
				if(ld.getLcmState()==lcmState){
					return false;
				}
			}
		}catch(Exception ignore){}
		return lifeService.addLifeStatusRecord(assetId, operation, type,lcmState, success,detail);
		
	}
	public boolean addLifeStatusIgnoreExist(String assetId,String operation,Operation type, LCMState lcmState, Boolean success,String detail){
        return lifeService.addLifeStatusRecord(assetId, operation, type,lcmState, success,detail);
        
    }
	/**
	 * get how long it has been in this lcm status in days
	 * @param assetId
	 * @param lcmState
	 * @return days
	 */
	public long getCurrentStatusDays(String assetId, LCMState lcmState) {
		if(null == assetId || null == lcmState) return -1;
		
		List<LifeStatusDetail> lifeStatusDetails = getLifeStatusDetail(assetId, false, null, null, null, 50, null, null);
		if(null != lifeStatusDetails && !lifeStatusDetails.isEmpty() && lcmState==lifeStatusDetails.get(0).getLcmState()){
			LifeStatusDetail previous = null;
			long days = -1;
			for (LifeStatusDetail lsd : lifeStatusDetails){			
				if(lcmState==lsd.getLcmState()||(lcmState==LCMState.InRepair && lsd.getLcmState()==LCMState.Repaired)){
					Date d1 = lsd.getUpdateTime();
					days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - d1.getTime())+1;						
				}else{
					break;										
				}
			}
			return days;
		}else{
			addLifeStatus(assetId, "getCurrentStatusDays", LifeStatusDetail.Operation.FUNCTION, lcmState, true, "sync history with current lcm state in userdata");
		}
		return 1;
		
	}
	
	
	/**
	 * get latest limit life status info
	 * @param assetId
	 * @param latest
	 * @param filter
	 * @param limit
	 * @return
	 */
	public List<LifeStatusDetail> getLifeStatusDetail(String assetId,Boolean latest,LCMState status, String operationName,Operation operationType, Integer limit,String start,String endate){
	
		return lifeService.getLifeStatusRecord(assetId, latest, status, operationName,operationType, limit,start,endate);
	}
	/**
	 * get latest job life status for asset
	 * @param assetId
	 * @return
	 */
	public LifeStatusDetail getLatestLifeStatus(String assetId){
		List<LifeStatusDetail> details = getLifeStatusDetail(assetId, true, null, null,null, null,null,null);
		if(null != details && !details.isEmpty()){
			return details.get(0);
		}
		return null;
	}
	
	
	public Date getLatestRepairedDate(String assetId) {
		if(null == assetId) return null;
		
		List<LifeStatusDetail> lifeStatusDetails = getLifeStatusDetail(assetId, true, LCMState.Repaired, null,null, null,null,null);
		if(null != lifeStatusDetails && !lifeStatusDetails.isEmpty()){			
			for(int i=0;i<lifeStatusDetails.size();i++){
				LifeStatusDetail d = lifeStatusDetails.get(i);
				if(d.getLcmState()== LCMState.Repaired){
					return d.getUpdateTime();
				}
			}
		}
		return null;
		
	}
	
	
	public List<String> getRecentFaultyAssets(String startDate, String endDate){
	    List<LifeStatusDetail> lifeStatusDetails = lifeService.getRecentFaultyAssets(startDate, endDate);
	    List<String> assets = new ArrayList<String>();
	    if(lifeStatusDetails != null && !lifeStatusDetails.isEmpty()) {
	        for(LifeStatusDetail entry : lifeStatusDetails) {
	            assets.add(entry.getAssetid());
	        }
	    }
	    return assets;
	}
	
	/**
	 * @desc check whether asset's lcmstate can change to error 
	 * @param assetid
	 * @return
	 */
	public  boolean errorState(String assetid){
		
		Calendar calendar = Calendar.getInstance();
		calendar.add(Calendar.DAY_OF_MONTH, PaasContext.getIntProperty("lcmstate.history.interval", -2));
		String startDate = DateUtil.day(calendar.getTime());
		List<LifeStatusDetail> details = getLifeStatusDetail(assetid, false, null, null, null, null, startDate, null);
		int count = 0;
		
		if(null != details && !details.isEmpty()){
			for(LifeStatusDetail lDetail : details){
				
				if(null != lDetail && LCMState.Down.equals(lDetail.getLcmState())){
					++count;
				}
			}
			// check lcmdate is always down
			if(count != details.size()){
				return false;
			}else{
				List<LifeStatusDetail> details2 = getLifeStatusDetail(assetid, true, null, null, null, null, null,startDate);
				if(null != details2 && !details2.isEmpty()){
					LifeStatusDetail detail = details2.get(0);	
					if(null != detail && LCMState.Down.equals(detail.getLcmState())){
						return true;
					}else{
						return false;
					}
				}else{
					return false;
				}
			}
		}else{
			List<LifeStatusDetail> details2 = getLifeStatusDetail(assetid, true, null, null, null, null, null,startDate);
			if(null != details2 && !details2.isEmpty()){
				LifeStatusDetail detail = details2.get(0);	
				if(null != detail && LCMState.Down.equals(detail.getLcmState())){
					return true;
				}else{
					return false;
				}
			}else{
				return false;
			}
		}
	
	}
	/**
	 * @desc check if status changes between good and error/down/downgraded over times in days 
	 * @param assetid, times, days
	 * @return
	 */
	public boolean isStatusFlippingOverThreshold(String assetid, int days, int times){
		try{
			Calendar calendar = Calendar.getInstance();
			calendar.add(Calendar.DAY_OF_MONTH, PaasContext.getIntProperty("lcmstate.history.interval", -days));
			String startDate = DateUtil.day(calendar.getTime());
			List<LifeStatusDetail> details = getLifeStatusDetail(assetid, false, null, null,null, null,startDate,null);
			int count = 0;
			boolean isGood = false;
			if(null != details && !details.isEmpty()){
				
				for(int i = details.size()-1; i>=0 ; i--){
					LifeStatusDetail lDetail = details.get(i);
					if(null != lDetail && LCMState.Good.equals(lDetail.getLcmState())){
						isGood=true;
					}else if(null != lDetail && LCMState.Error.equals(lDetail.getLcmState()) || LCMState.Down.equals(lDetail.getLcmState()) ||LCMState.DownGraded.equals(lDetail.getLcmState())){
						if(isGood){
							++count;
						}
						isGood=false;
						
					}else if(LCMState.InRepair.equals(lDetail.getLcmState()) || LCMState.Repaired.equals(lDetail.getLcmState())){
						count = 0;
						isGood=false;
					}else{
						isGood=false;
					}
				}
				// check lcmdate is always down
				if(count < times){
					return false;
				}else{
					return true;
				}
			}else{
				return false;
			}
		}catch(Exception e){
			return false;
		}
		
	}
	
	
	/**
	 * @desc check if status changes between good and error/down/downgraded over times in days 
	 * @param assetid, times, days
	 * @return
	 */
	public boolean isRepeatedBreakfixOverThreshold(String assetid, int days, int times){
		try{
			Calendar calendar = Calendar.getInstance();
			calendar.add(Calendar.DAY_OF_MONTH, -days);
			String startDate = DateUtil.day(calendar.getTime());
			List<LifeStatusDetail> details = getLifeStatusDetail(assetid, false, null, null,null, null,startDate,null);
			int count = 0;
			boolean isGood = false;
			if(null != details && !details.isEmpty()){
				
				for(int i = details.size()-1; i>=0 ; i--){
					LifeStatusDetail lDetail = details.get(i);
					if(null != lDetail && (LCMState.Good.equals(lDetail.getLcmState()) || LCMState.Registered.equals(lDetail.getLcmState()))){
						isGood=true;
					}else if(null != lDetail && (LCMState.InRepair.equals(lDetail.getLcmState()) || LCMState.Repaired.equals(lDetail.getLcmState()))){
						if(isGood){
							++count;
						}
						isGood=false;
					}
				}
				// check lcmdate is always down
				if(count < times){
					return false;
				}else{
					return true;
				}
			}else{
				return false;
			}
		}catch(Exception e){
			return false;
		}
		
	}
	/**
	 * @desc check if status keep in error over given days 
	 * @param assetid, times, days
	 * @return
	 */
	public boolean isStatusInErrorOverThreshold(String assetid, int days){
		try{
			Calendar calendar = Calendar.getInstance();
			calendar.add(Calendar.DAY_OF_MONTH, PaasContext.getIntProperty("lcmstate.history.interval", -days));
			String startDate = DateUtil.day(calendar.getTime());
			List<LifeStatusDetail> details = getLifeStatusDetail(assetid, false, null, null,null, null,startDate,null);
			
			if(null != details && !details.isEmpty()){
				for(LifeStatusDetail lDetail : details){					
					if(null != lDetail && !LCMState.Error.equals(lDetail.getLcmState())){
						return false;
					}
				}				
			}else{
				return false;
			}
			return true;
		}catch(Exception e){
			return false;
		}
		
	}
	
	
}
