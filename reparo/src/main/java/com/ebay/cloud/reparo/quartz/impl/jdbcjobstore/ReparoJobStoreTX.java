package com.ebay.cloud.reparo.quartz.impl.jdbcjobstore;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.quartz.Calendar;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.JobPersistenceException;
import org.quartz.TriggerKey;
import org.quartz.impl.JobDetailImpl;
import org.quartz.impl.jdbcjobstore.DriverDelegate;
import org.quartz.impl.jdbcjobstore.FiredTriggerRecord;
import org.quartz.impl.jdbcjobstore.JobStoreTX;
import org.quartz.impl.jdbcjobstore.NoSuchDelegateException;
import org.quartz.impl.jdbcjobstore.SchedulerStateRecord;
import org.quartz.impl.jdbcjobstore.TriggerStatus;
import org.quartz.impl.matchers.GroupMatcher;
import org.quartz.spi.ClassLoadHelper;
import org.quartz.spi.OperableTrigger;
import org.quartz.utils.Key;

import com.ebay.cloud.reparo.util.LOG;
import com.jcraft.jsch.Logger;

/**
 * override some exiting behavior of quartz to improve
 * 1. skip job with corrupted job data
 * @author jizou
 *
 */
public class ReparoJobStoreTX extends JobStoreTX{

	private DriverDelegate reparoDelegate;
	private static String CORRUPTED_JOB_DATA="BADDATA";
	
	/**
	 * override original method to
	 * skip the one with corrupt job data
	 */
	@Override
    protected List<OperableTrigger> acquireNextTrigger(Connection conn, long noLaterThan, int maxCount, long timeWindow)
        throws JobPersistenceException {
    	if (timeWindow < 0) {
          throw new IllegalArgumentException();
        }
        
    	List<OperableTrigger> acquiredTriggers = new ArrayList<OperableTrigger>();
        Set<JobKey> acquiredJobKeysForNoConcurrentExec = new HashSet<JobKey>();
        final int MAX_DO_LOOP_RETRY = 3;
        int currentLoopCount = 0;
        long firstAcquiredTriggerFireTime = 0;
        
        do {
        	currentLoopCount ++;
            try {
                List<TriggerKey> keys = getDelegate().selectTriggerToAcquire(conn, noLaterThan + timeWindow, getMisfireTime(), maxCount);
            	
            	// No trigger is ready to fire yet.
            	if (keys == null || keys.size() == 0)
            		return acquiredTriggers;
            	
            	for(TriggerKey triggerKey: keys) {
	                // If our trigger is no longer available, try a new one.
            		OperableTrigger nextTrigger = retrieveTrigger(conn, triggerKey);
	                if(nextTrigger == null) {
	                    continue; // next trigger
	                }
	                
	                // If trigger's job is set as @DisallowConcurrentExecution, and it has already been added to result, then
	                // put it back into the timeTriggers set and continue to search for next trigger.
	            	JobKey jobKey = nextTrigger.getJobKey();
	            	JobDetail job=null;
	            	try{
	            		job = getDelegate().selectJobDetail(conn, jobKey, getClassLoadHelper());
	            	}catch (IOException ie){
	            		//do not pick up again
	            		getDelegate().updateTriggerStateFromOtherState(conn, triggerKey, CORRUPTED_JOB_DATA, STATE_WAITING);
	            		continue;
	            	}catch (ClassNotFoundException ce){
	            		//do not pick up again
	            		getDelegate().updateTriggerStateFromOtherState(conn, triggerKey, CORRUPTED_JOB_DATA, STATE_WAITING);
	            		continue;
	            	}
	            	if (job==null){
	            		//do not pick up again
	            		getDelegate().updateTriggerStateFromOtherState(conn, triggerKey, CORRUPTED_JOB_DATA, STATE_WAITING);
	            		continue;
	            	}
	            	
	            	if (job.isConcurrentExectionDisallowed()) {
	            		if (acquiredJobKeysForNoConcurrentExec.contains(jobKey)) {
		            		continue; // next trigger
	            		} else {
	                        acquiredJobKeysForNoConcurrentExec.add(jobKey);
	            		}
	            	}
	                
	                // We now have a acquired trigger, let's add to return list.
	            	// If our trigger was no longer in the expected state, try a new one.
	                int rowsUpdated = getDelegate().updateTriggerStateFromOtherState(conn, triggerKey, STATE_ACQUIRED, STATE_WAITING);
	                if (rowsUpdated <= 0) {
	                	// TODO: Hum... shouldn't we log a warning here?
	                    continue; // next trigger
	                }
	            	nextTrigger.setFireInstanceId(getFiredTriggerRecordId());
	                getDelegate().insertFiredTrigger(conn, nextTrigger, STATE_ACQUIRED, null);

	                acquiredTriggers.add(nextTrigger);
	                if(firstAcquiredTriggerFireTime == 0)
	                    firstAcquiredTriggerFireTime = nextTrigger.getNextFireTime().getTime();
            	}

            	// if we didn't end up with any trigger to fire from that first
            	// batch, try again for another batch. We allow with a max retry count.
            	if(acquiredTriggers.size() == 0 && currentLoopCount < MAX_DO_LOOP_RETRY) {
                    continue;
                }
            	
            	// We are done with the while loop.
            	break;
            } catch (Exception e) {
                throw new JobPersistenceException(
                          "Couldn't acquire next trigger: " + e.getMessage(), e);
            }
        } while (true);
        
        // Return the acquired trigger list
        return acquiredTriggers;
    }

	private static class ReparoDelegate implements DriverDelegate {

		private DriverDelegate old;
		protected ReparoDelegate(DriverDelegate old){
			this.old=old;
		}
		/* Quartz version 2.1.7 : initialize()
		@Override
		public void initialize(String initString)
				throws NoSuchDelegateException {
			old.initialize(initString);

		}*/
		@Override
		public int updateTriggerStatesFromOtherStates(Connection conn,
				String newState, String oldState1, String oldState2)
						throws SQLException {
			return old.updateTriggerStatesFromOtherStates(conn, newState, oldState1, oldState2);
		}
		@Override
		public List<TriggerKey> selectMisfiredTriggers(Connection conn,
				long ts) throws SQLException {
			return old.selectMisfiredTriggers(conn,ts);
		}
		@Override
		public List<TriggerKey> selectMisfiredTriggersInState(
				Connection conn, String state, long ts) throws SQLException {
			return old.selectMisfiredTriggersInState(conn,state,ts);
		}
		@Override
		public boolean hasMisfiredTriggersInState(Connection conn,
				String state1, long ts, int count,
				List<TriggerKey> resultList) throws SQLException {
			return old.hasMisfiredTriggersInState(conn, state1, ts, count, resultList);
		}
		@Override
		public int countMisfiredTriggersInState(Connection conn,
				String state1, long ts) throws SQLException {
			return old.countMisfiredTriggersInState(conn, state1, ts);
		}
		@Override
		public List<TriggerKey> selectMisfiredTriggersInGroupInState(
				Connection conn, String groupName, String state, long ts)
						throws SQLException {
			return old.selectMisfiredTriggersInGroupInState(conn,groupName,state,ts);
		}
		@Override
		public List<OperableTrigger> selectTriggersForRecoveringJobs(
				Connection conn) throws SQLException, IOException,
				ClassNotFoundException {
			return old.selectTriggersForRecoveringJobs(conn);
		}
		@Override
		public int deleteFiredTriggers(Connection conn) throws SQLException {
			return old.deleteFiredTriggers(conn);
		}
		@Override
		public int deleteFiredTriggers(Connection conn, String instanceId)
				throws SQLException {
			return old.deleteFiredTriggers(conn, instanceId);
		}
		@Override
		public int insertJobDetail(Connection conn, JobDetail job)
				throws IOException, SQLException {
			return old.insertJobDetail(conn, job);
		}
		@Override
		public int updateJobDetail(Connection conn, JobDetail job)
				throws IOException, SQLException {
			return old.updateJobDetail(conn, job);
		}
		@Override
		public List<TriggerKey> selectTriggerKeysForJob(Connection conn,
				JobKey jobKey) throws SQLException {
			return old.selectTriggerKeysForJob(conn,jobKey);
		}
		@Override
		public int deleteJobDetail(Connection conn, JobKey jobKey)
				throws SQLException {
			return old.deleteJobDetail(conn, jobKey);
		}
		@Override
		public boolean isJobNonConcurrent(Connection conn, JobKey jobKey)
				throws SQLException {
			return old.isJobNonConcurrent(conn, jobKey);
		}
		@Override
		public boolean jobExists(Connection conn, JobKey jobKey)
				throws SQLException {
			return old.jobExists(conn, jobKey);
		}
		@Override
		public int updateJobData(Connection conn, JobDetail job)
				throws IOException, SQLException {
			return old.updateJobData(conn, job);
		}

		@Override
		public JobDetail selectJobDetail(Connection conn, JobKey jobKey,
				ClassLoadHelper loadHelper) throws SQLException, ClassNotFoundException, IOException {
			try{
				return old.selectJobDetail(conn, jobKey, loadHelper);
			}catch (ClassNotFoundException ce){
				LOG.ERROR(this, "[ClassNotFoundException] Corrupted job data:"+jobKey.getName()+(ce.getMessage()!=null?ce.getMessage():""));
				throw ce;
			}catch(IOException ie){
				LOG.ERROR(this, "[IOException] Corrupted job data :"+jobKey.getName()+(ie.getMessage()!=null?ie.getMessage():""));
				throw ie;
			}catch(Exception e){
				LOG.ERROR(this, "[Exception] Corrupted job data :"+jobKey.getName()+(e.getMessage()!=null?e.getMessage():""));
				throw e;
			}
		}

		@Override
		public int selectNumJobs(Connection conn) throws SQLException {
			return old.selectNumJobs(conn);
		}
		@Override
		public List<String> selectJobGroups(Connection conn)
				throws SQLException {
			return old.selectJobGroups(conn);
		}
		@Override
		public Set<JobKey> selectJobsInGroup(Connection conn,
				GroupMatcher<JobKey> matcher) throws SQLException {
			return old.selectJobsInGroup(conn, matcher);
		}
		@Override
		public int insertTrigger(Connection conn, OperableTrigger trigger,
				String state, JobDetail jobDetail) throws SQLException,
				IOException {
			return old.insertTrigger(conn, trigger, state, jobDetail);
		}
		@Override
		public int updateTrigger(Connection conn, OperableTrigger trigger,
				String state, JobDetail jobDetail) throws SQLException,
				IOException {
			return old.updateTrigger(conn, trigger, state, jobDetail);
		}
		@Override
		public boolean triggerExists(Connection conn, TriggerKey triggerKey)
				throws SQLException {
			return old.triggerExists(conn, triggerKey);
		}
		@Override
		public int updateTriggerState(Connection conn,
				TriggerKey triggerKey, String state) throws SQLException {
			return old.updateTriggerState(conn, triggerKey, state);
		}
		@Override
		public int updateTriggerStateFromOtherState(Connection conn,
				TriggerKey triggerKey, String newState, String oldState)
						throws SQLException {
			return old.updateTriggerStateFromOtherState(conn,triggerKey,newState,oldState);
		}
		@Override
		public int updateTriggerStateFromOtherStates(Connection conn,
				TriggerKey triggerKey, String newState, String oldState1,
				String oldState2, String oldState3) throws SQLException {
			return old.updateTriggerStateFromOtherStates(conn,triggerKey,newState,oldState1,oldState2,oldState3);
		}
		@Override
		public int updateTriggerGroupStateFromOtherStates(Connection conn,
				GroupMatcher<TriggerKey> matcher, String newState,
				String oldState1, String oldState2, String oldState3)
						throws SQLException {
			return old.updateTriggerGroupStateFromOtherStates(conn, matcher, newState, oldState1, oldState2, oldState3);
		}
		@Override
		public int updateTriggerGroupStateFromOtherState(Connection conn,
				GroupMatcher<TriggerKey> matcher, String newState,
				String oldState) throws SQLException {
			return old.updateTriggerGroupStateFromOtherState(conn, matcher, newState, oldState);
		}
		@Override
		public int updateTriggerStatesForJob(Connection conn,
				JobKey jobKey, String state) throws SQLException {
			return old.updateTriggerStatesForJob(conn, jobKey, state);
		}
		@Override
		public int updateTriggerStatesForJobFromOtherState(Connection conn,
				JobKey jobKey, String state, String oldState)
						throws SQLException {
			return old.updateTriggerStatesForJobFromOtherState(conn,jobKey,state,oldState);
		}
		@Override
		public int deleteTrigger(Connection conn, TriggerKey triggerKey)
				throws SQLException {
			return old.deleteTrigger(conn, triggerKey);
		}
		@Override
		public int selectNumTriggersForJob(Connection conn, JobKey jobKey)
				throws SQLException {
			return old.selectNumTriggersForJob(conn, jobKey);
		}
		@Override
		public JobDetail selectJobForTrigger(Connection conn,
				ClassLoadHelper loadHelper, TriggerKey triggerKey)
						throws ClassNotFoundException, SQLException {
			return old.selectJobForTrigger(conn, loadHelper, triggerKey);
		}
		@Override
		public List<OperableTrigger> selectTriggersForJob(Connection conn,
				JobKey jobKey) throws SQLException, ClassNotFoundException,
				IOException, JobPersistenceException {
			return old.selectTriggersForJob(conn, jobKey);
		}
		@Override
		public List<OperableTrigger> selectTriggersForCalendar(
				Connection conn, String calName) throws SQLException,
				ClassNotFoundException, IOException,
				JobPersistenceException {
			return old.selectTriggersForCalendar(conn, calName);
		}
		@Override
		public OperableTrigger selectTrigger(Connection conn,
				TriggerKey triggerKey) throws SQLException,
				ClassNotFoundException, IOException,
				JobPersistenceException {
			return old.selectTrigger(conn,triggerKey);
		}
		@Override
		public JobDataMap selectTriggerJobDataMap(Connection conn,
				String triggerName, String groupName) throws SQLException,
				ClassNotFoundException, IOException {
			return old.selectTriggerJobDataMap(conn, triggerName, groupName);
		}
		@Override
		public String selectTriggerState(Connection conn,
				TriggerKey triggerKey) throws SQLException {
			return old.selectTriggerState(conn, triggerKey);
		}
		@Override
		public TriggerStatus selectTriggerStatus(Connection conn,
				TriggerKey triggerKey) throws SQLException {
			return old.selectTriggerStatus(conn, triggerKey);
		}
		@Override
		public int selectNumTriggers(Connection conn) throws SQLException {
			return old.selectNumTriggers(conn);
		}
		@Override
		public List<String> selectTriggerGroups(Connection conn)
				throws SQLException {
			return old.selectTriggerGroups(conn);
		}
		@Override
		public List<String> selectTriggerGroups(Connection conn,
				GroupMatcher<TriggerKey> matcher) throws SQLException {
			return old.selectTriggerGroups(conn);
		}
		@Override
		public Set<TriggerKey> selectTriggersInGroup(Connection conn,
				GroupMatcher<TriggerKey> matcher) throws SQLException {
			return old.selectTriggersInGroup(conn,matcher);
		}
		@Override
		public List<TriggerKey> selectTriggersInState(Connection conn,
				String state) throws SQLException {
			return old.selectTriggersInState(conn, state);
		}
		@Override
		public int insertPausedTriggerGroup(Connection conn,
				String groupName) throws SQLException {
			return old.insertPausedTriggerGroup(conn, groupName);
		}
		@Override
		public int deletePausedTriggerGroup(Connection conn,
				String groupName) throws SQLException {
			return old.deletePausedTriggerGroup(conn, groupName);
		}
		@Override
		public int deletePausedTriggerGroup(Connection conn,
				GroupMatcher<TriggerKey> matcher) throws SQLException {
			return old.deletePausedTriggerGroup(conn, matcher);
		}
		@Override
		public int deleteAllPausedTriggerGroups(Connection conn)
				throws SQLException {
			return old.deleteAllPausedTriggerGroups(conn);
		}
		@Override
		public boolean isTriggerGroupPaused(Connection conn,
				String groupName) throws SQLException {
			return old.isTriggerGroupPaused(conn, groupName);
		}
		@Override
		public Set<String> selectPausedTriggerGroups(Connection conn)
				throws SQLException {
			return old.selectPausedTriggerGroups(conn);
		}
		@Override
		public boolean isExistingTriggerGroup(Connection conn,
				String groupName) throws SQLException {
			return old.isExistingTriggerGroup(conn, groupName);
		}
		@Override
		public int insertCalendar(Connection conn, String calendarName,
				Calendar calendar) throws IOException, SQLException {
			return old.insertCalendar(conn, calendarName, calendar);
		}
		@Override
		public int updateCalendar(Connection conn, String calendarName,
				Calendar calendar) throws IOException, SQLException {
			return old.updateCalendar(conn, calendarName, calendar);
		}
		@Override
		public boolean calendarExists(Connection conn, String calendarName)
				throws SQLException {
			return old.calendarExists(conn, calendarName);
		}
		@Override
		public Calendar selectCalendar(Connection conn, String calendarName)
				throws ClassNotFoundException, IOException, SQLException {
			return old.selectCalendar(conn, calendarName);
		}
		@Override
		public boolean calendarIsReferenced(Connection conn,
				String calendarName) throws SQLException {
			return old.calendarIsReferenced(conn, calendarName);
		}
		@Override
		public int deleteCalendar(Connection conn, String calendarName)
				throws SQLException {
			return old.deleteCalendar(conn, calendarName);
		}
		@Override
		public int selectNumCalendars(Connection conn) throws SQLException {
			return old.selectNumCalendars(conn);
		}
		@Override
		public List<String> selectCalendars(Connection conn)
				throws SQLException {
			return old.selectCalendars(conn);
		}
		@Override
		public long selectNextFireTime(Connection conn) throws SQLException {
			return old.selectNextFireTime(conn);
		}
		@Override
		public Key<?> selectTriggerForFireTime(Connection conn,
				long fireTime) throws SQLException {
			return old.selectTriggerForFireTime(conn, fireTime);
		}
		@Override
		public List<TriggerKey> selectTriggerToAcquire(Connection conn,
				long noLaterThan, long noEarlierThan) throws SQLException {
			return old.selectTriggerToAcquire(conn, noLaterThan, noEarlierThan);
		}
		@Override
		public List<TriggerKey> selectTriggerToAcquire(Connection conn,
				long noLaterThan, long noEarlierThan, int maxCount)
						throws SQLException {
			return old.selectTriggerToAcquire(conn, noLaterThan, noEarlierThan);
		}
		@Override
		public int insertFiredTrigger(Connection conn,
				OperableTrigger trigger, String state, JobDetail jobDetail)
						throws SQLException {
			return old.insertFiredTrigger(conn, trigger, state, jobDetail);
		}
		@Override
		public int updateFiredTrigger(Connection conn,
				OperableTrigger trigger, String state, JobDetail jobDetail)
						throws SQLException {

			return old.updateFiredTrigger(conn, trigger, state, jobDetail);
		}
		@Override
		public List<FiredTriggerRecord> selectFiredTriggerRecords(
				Connection conn, String triggerName, String groupName)
						throws SQLException {

			return old.selectFiredTriggerRecords(conn, triggerName, groupName);
		}
		@Override
		public List<FiredTriggerRecord> selectFiredTriggerRecordsByJob(
				Connection conn, String jobName, String groupName)
						throws SQLException {

			return old.selectFiredTriggerRecordsByJob(conn, jobName, groupName);
		}
		@Override
		public List<FiredTriggerRecord> selectInstancesFiredTriggerRecords(
				Connection conn, String instanceName) throws SQLException {

			return old.selectInstancesFiredTriggerRecords(conn,instanceName);
		}
		@Override
		public Set<String> selectFiredTriggerInstanceNames(Connection conn)
				throws SQLException {

			return old.selectFiredTriggerInstanceNames(conn);
		}
		@Override
		public int deleteFiredTrigger(Connection conn, String entryId)
				throws SQLException {

			return old.deleteFiredTrigger(conn, entryId);
		}
		@Override
		public int selectJobExecutionCount(Connection conn, JobKey jobKey)
				throws SQLException {

			return old.selectJobExecutionCount(conn, jobKey);
		}
		@Override
		public int insertSchedulerState(Connection conn, String instanceId,
				long checkInTime, long interval) throws SQLException {

			return old.insertSchedulerState(conn, instanceId, checkInTime, interval);
		}
		@Override
		public int deleteSchedulerState(Connection conn, String instanceId)
				throws SQLException {

			return old.deleteSchedulerState(conn, instanceId);
		}
		@Override
		public int updateSchedulerState(Connection conn, String instanceId,
				long checkInTime) throws SQLException {

			return old.updateSchedulerState(conn, instanceId, checkInTime);
		}
		@Override
		public List<SchedulerStateRecord> selectSchedulerStateRecords(
				Connection conn, String instanceId) throws SQLException {

			return old.selectSchedulerStateRecords(conn, instanceId);
		}
		@Override
		public void clearData(Connection conn) throws SQLException {

			old.clearData(conn);

		}
		@Override
		public void initialize(org.slf4j.Logger logger, String tablePrefix, String schedName, String instanceId,
				ClassLoadHelper classLoadHelper, boolean useProperties, String initString)
				throws NoSuchDelegateException {
			old.initialize(logger, tablePrefix, schedName, instanceId, classLoadHelper, useProperties, initString);
			
		}
		@Override
		public JobDetail selectJobForTrigger(Connection conn, ClassLoadHelper loadHelper, TriggerKey triggerKey,
				boolean loadJobClass) throws ClassNotFoundException, SQLException {
			return old.selectJobForTrigger(conn, loadHelper, triggerKey, loadJobClass);
		}

	}

	@Override
	protected DriverDelegate getDelegate() throws NoSuchDelegateException {
		if (reparoDelegate != null) {
			return reparoDelegate;
		}

		DriverDelegate old = super.getDelegate();
		reparoDelegate = new ReparoDelegate(old);
		return  reparoDelegate;
	}

}
