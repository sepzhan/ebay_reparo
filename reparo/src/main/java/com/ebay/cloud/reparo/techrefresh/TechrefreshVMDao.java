package com.ebay.cloud.reparo.techrefresh;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.db.EntityBuilder;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.Status;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.SubStatus;
import com.ebay.cloud.reparo.util.LOG;

public class TechrefreshVMDao {
	public EntityResult getScheduledTechrefreshVMBefore(Date checkDate,
			String migrationPath, int batchSize) throws Exception {
		String where="date_scheduled is not null and date_scheduled<? and status=? and migration_path=?";
		Object[] params=new Object[4];
		params[0]=checkDate;
		params[1]=TechrefreshStatus.Status.Scheduled.toString();
		params[2]=migrationPath;
		params[3]=batchSize;
		return searchVM(where,null,"0,?", params);
	}

	public EntityResult searchVMStatusSummary(String where, Object[] params) throws Exception {
		EntityResult result=new EntityResult();
		Connection conn=null;
		PreparedStatement stmt=null;
		ResultSet rs=null;
		String[] keys={"status","total"};
		StringBuffer sql=new StringBuffer();
		int i=0;
		Entity vm =null;

		String findSql="select status,count(*) total"
				+ " from reparo_techrefresh_vm";
		sql.append(findSql);
		if (where!=null){
			sql.append(" where ").append(where);
		}
		sql.append(" group by status");
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(sql.toString());
			if (params!=null){
				for (Object p:params){
					stmt.setObject(i+1, params[i++]);
				}
			}
			rs=stmt.executeQuery();
			while(rs.next()){
				vm=EntityBuilder.buildFromRS("techrefreshvmsummary", rs, keys, "status");
			}
			result.appendResult(vm);
			return result;
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to query techrefresh vm summary"+e.getMessage());
			throw e;
		} finally {
			try {
				if (rs!=null)
					rs.close();
			} catch (Exception sa) {
				//ignore
			}
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}	
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException sq) {
				LOG.WARN(this, sq, "Failure closing DB connection");
			}
		}
	}

	public EntityResult searchVM(String where, String orderBy, String limit, Object[] params) throws Exception {
		String[] keys={"id","fqdn","uuid","ip","az","project_vpc","tenants","project_members","src_hypervisor_fqdn","src_asset_id","src_rack_id",
				"migration_path","dest_hypervisor_fqdn","date_created","date_modified","date_scheduled","date_notified","status","sub_status","note","function","function_nug","dc",
				"function_id","function_managedby","current_job","current_job_count","function_arch","node_type","batch_id"};
		StringBuffer sql=new StringBuffer();

		String findSql="select * from reparo_techrefresh_vm";
		sql.append(findSql);
		if (where!=null){
			sql.append(" where ").append(where);
		}
		if(orderBy !=null){
			sql.append(" order by ").append(orderBy);
		}
		if (limit !=null){
			sql.append(" limit ").append(limit);
		}
		try {
			return DBAccess.query(createEntityResultHandler("techrefreshvm", keys, "id"), sql.toString(), params == null ? new Object[0] : params);
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to query techrefresh vm"+e.getMessage());
			throw e;
		}
	}
	
	/**
	 * for techrefresh ui list view 
	 * @param where
	 * @param orderBy
	 * @param limit
	 * @param params
	 * @return
	 * @throws Exception
	 */
	public EntityResult searchVMForView(String where, String orderBy, String limit, Object[] params) throws Exception {
		EntityResult result=new EntityResult();
		Connection conn=null;
		PreparedStatement stmt=null;
		ResultSet rs=null;
		String[] keys={"id","fqdn","ip","tenants","src_asset_id","src_rack_id",
				"migration_path","date_created","date_modified","date_scheduled","status","sub_status","note","batch_id","next_step_date_scheduled", "uuid", "az"};
		StringBuffer sql=new StringBuffer();
		int i=0;
		Entity vm =null;

		String findSql="select v.id, v.fqdn,v.ip, v.src_asset_id, v.src_rack_id,v.tenants,v.migration_path,v.date_created,v.date_scheduled,v.date_modified,v.status,v.sub_status,v.note,"
				+ " v.batch_id,b.next_step_date_scheduled, v.uuid, v.az"
				+ " from reparo_techrefresh_vm v left join reparo_techrefresh_batch b on v.batch_id=b.batch_id  ";
		sql.append(findSql);
		if (where!=null){
			sql.append(" where ").append(where);
		}
		if(orderBy !=null){
			sql.append(" order by ").append(orderBy);
		}
		if (limit !=null){
			sql.append(" limit ").append(limit);
		}
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(sql.toString());
			if (params!=null){
				for (Object p:params){
					stmt.setObject(i+1, params[i++]);
				}
			}
			rs=stmt.executeQuery();
			while(rs.next()){
				vm=EntityBuilder.buildFromRS("techrefreshvmforview", rs, keys, "id");
				result.appendResult(vm);
			}
			return result;
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to query techrefresh vm for view"+e.getMessage());
			throw e;
		} finally {
			try {
				if (rs!=null)
					rs.close();
			} catch (Exception sa) {
				//ignore
			}
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}

			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException sq) {
				LOG.WARN(this, sq, "Failure closing DB connection");
			}
		}
	}

	public EntityResult getNotUpdatedTechrefreshVMAfter(Date checkDate,String migrationPath) throws Exception {
		String where=" date_modified<? "
				+ "and status<>? and migration_path=?";
		Object[] params=new Object[3];
		params[0]=checkDate;
		params[1]=TechrefreshStatus.Status.Techrefreshed.toString();
		params[2]=migrationPath;
		return searchVM(where,null,null, params);
	}

	public int addTechrefreshVMToDB(Date modifiedDate,String assetid, String rackid, String hvFqdn,
			String hvIP, String nodeType,String fqdn,String ip,String projectVPC,
			String uuid,String az,String tenants,String projectMembers, String dc, String function, String functionArch,String functionNug,String functionManagedBy, String functionId, String migrationPath) throws Exception{
		Connection conn=null;
		PreparedStatement stmt=null;
		ResultSet rs=null;
		Integer id=null;
		String curTenants=null;
		String curProjectMembers=null;
		String curMigrationPath=null;
		String curStatus =null;
		//can not identify a vm
		if (fqdn==null || hvFqdn==null){
			return 0;
		}
		if (dc==null && az !=null && az.length()>3){
			dc=az.substring(0, 3);
		}
		String findSql="select id,tenants,project_members,migration_path,status from reparo_techrefresh_vm where fqdn=? and src_hypervisor_fqdn=?";
		String updateSql="update reparo_techrefresh_vm set src_rack_id=?, src_asset_id=?,project_vpc=?,ip=?,uuid=?,az=?,tenants=?,project_members=?,migration_path=?,date_modified=?,dc=?,function=?,function_nug=?,function_ManagedBy=?,function_id =?,function_arch=?,node_type=? where id=?";
		String insertSql="insert into reparo_techrefresh_vm(src_rack_id,src_asset_id,src_hypervisor_fqdn,fqdn,ip,uuid,az,"
				+ "project_vpc,tenants,project_members,migration_path,date_created,date_modified,status,dc,function,function_nug,"
				+ "function_ManagedBy,function_id,current_job_count,function_arch,node_type) "+
				"values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(findSql);
			stmt.setString(1, fqdn);
			stmt.setString(2, hvFqdn);
			//stmt.setString(3, TechrefreshStatus.Status.Techrefreshed.toString());
			rs=stmt.executeQuery();
			if (rs.next()){
				id=rs.getInt(1);
				curTenants=rs.getString(2);
				curProjectMembers=rs.getString(3);
				curMigrationPath=rs.getString(4);
				curStatus=rs.getString(5);
			}

			String formattdrackid=rackid;
			//in case it is too long
			if(formattdrackid!=null && formattdrackid.length()>100){
				formattdrackid=formattdrackid.substring(0,100);
			}

			String formattdassetid=assetid;
			//in case it is too long
			if(formattdassetid!=null && formattdassetid.length()>100){
				formattdassetid=formattdassetid.substring(0,100);
			}
			String formattdprojectVPC=projectVPC;
			//in case it is too long
			if(formattdprojectVPC!=null && formattdprojectVPC.length()>50){
				formattdprojectVPC=formattdprojectVPC.substring(0,50);
			}

			String formattdips=ip;
			//in case it is too long
			if(formattdips!=null && formattdips.length()>2000){
				formattdips=formattdips.substring(0,2000);
			}
			String formattdProjectMembers=projectMembers;
			//in case it is too long
			if(projectMembers!=null && projectMembers.length()>2000){
				formattdProjectMembers=projectMembers.substring(0,2000);
			}
			String formattduuid=uuid;
			//in case it is too long
			if(formattduuid!=null && formattduuid.length()>100){
				formattduuid=formattduuid.substring(0,100);
			}
			String formattdaz=az;
			//in case it is too long
			if(formattdaz!=null && formattdaz.length()>30){
				formattdaz=formattdaz.substring(0,30);
			}
			String formattdtenants=tenants;
			//in case it is too long
			if(formattdtenants!=null && formattdtenants.length()>200){
				formattdtenants=formattdtenants.substring(0,200);
			}
			String formattddc=dc;
			//in case it is too long
			if(formattddc!=null && formattddc.length()>3){
				formattddc=formattddc.substring(0,3);
			}
			String formattdfunction=function;
			//in case it is too long
			if(formattdfunction!=null && formattdfunction.length()>1000){
				formattdfunction=formattdfunction.substring(0,1000);
			}
			String formattdfunctionNug=functionNug;
			//in case it is too long
			if(formattdfunctionNug!=null && formattdfunctionNug.length()>200){
				formattdfunctionNug=formattdfunctionNug.substring(0,200);
			}
			String formattdfunctionManagedBy=functionManagedBy;
			//in case it is too long
			if(formattdfunctionManagedBy!=null && formattdfunctionManagedBy.length()>200){
				formattdfunctionManagedBy=formattdfunctionManagedBy.substring(0,200);
			}

			String formattdfunctionId=functionId;
			//in case it is too long
			if(formattdfunctionId!=null && formattdfunctionId.length()>500){
				formattdfunctionId=formattdfunctionId.substring(0,500);
			}
			
			String formattdfunctionArch=functionArch;
			//in case it is too long
			if(formattdfunctionArch!=null && formattdfunctionArch.length()>100){
				formattdfunctionArch=formattdfunctionArch.substring(0,100);
			}	
			
			if (id !=null){
				if (!TechrefreshStatus.Status.Pending.toString().equals(curStatus) 
						&& curMigrationPath!=null && (! curMigrationPath.equalsIgnoreCase(migrationPath))){
					//techrefresh started on different migration path already, do not change the migration path and records anymore
					return 0;
				}
				stmt.clearParameters();
				stmt=conn.prepareStatement(updateSql);
				//do not override existing found tenants and projectMembers
				if (StringUtils.isEmpty(formattdtenants) && !StringUtils.isEmpty(curTenants)) {
					formattdtenants = curTenants;
				}
				if (StringUtils.isEmpty(formattdProjectMembers) && !StringUtils.isEmpty(curProjectMembers)) {
					formattdProjectMembers = curProjectMembers;
				}
				stmt.setString(1, formattdrackid);
				stmt.setString(2, formattdassetid);
				stmt.setString(3, formattdprojectVPC);
				stmt.setString(4, formattdips);
				stmt.setString(5, formattduuid);
				stmt.setString(6, formattdaz);
				stmt.setString(7, formattdtenants);
				stmt.setString(8, formattdProjectMembers);
				stmt.setString(9, migrationPath);
				stmt.setTimestamp(10, new java.sql.Timestamp(modifiedDate.getTime()));
				stmt.setString(11, formattddc);
				stmt.setString(12, formattdfunction);
				stmt.setString(13, formattdfunctionNug);
				stmt.setString(14, formattdfunctionManagedBy);
				stmt.setString(15, formattdfunctionId);
				stmt.setString(16, formattdfunctionArch);
				stmt.setString(17, nodeType==null?"VM":nodeType);
				stmt.setInt(18, id);
				stmt.executeUpdate();
			}else{
				stmt.clearParameters();
				stmt=conn.prepareStatement(insertSql);
				stmt.setString(1, formattdrackid);
				stmt.setString(2, formattdassetid);
				stmt.setString(3, hvFqdn);
				stmt.setString(4, fqdn);
				stmt.setString(5, formattdips);
				stmt.setString(6, formattduuid);
				stmt.setString(7, formattdaz);
				stmt.setString(8, formattdprojectVPC);
				stmt.setString(9, formattdtenants);
				stmt.setString(10, formattdProjectMembers);
				stmt.setString(11, migrationPath);
				stmt.setTimestamp(12, new java.sql.Timestamp(modifiedDate.getTime()));
				stmt.setTimestamp(13, new java.sql.Timestamp(modifiedDate.getTime()));
				stmt.setString(14, TechrefreshStatus.Status.Pending.toString());
				stmt.setString(15, formattddc);
				stmt.setString(16, formattdfunction);
				stmt.setString(17, formattdfunctionNug);
				stmt.setString(18, formattdfunctionManagedBy);
				stmt.setString(19, formattdfunctionId);
				stmt.setInt(20, 0);
				stmt.setString(21, formattdfunctionArch);
				stmt.setString(22, nodeType==null?"VM":nodeType);


				stmt.execute();
			}
			return 1;
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update identified vms."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try {
				if (rs!=null)
					rs.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
	}

	public void updateVMTechrefreshStatus(Integer id, Status status, SubStatus subStatus,
			String destHvFqdn,String note, String updateUser) throws Exception{
		if (id==null){
			return;
		}
		String updateSql="update reparo_techrefresh_vm set dest_hypervisor_fqdn=?, status=?,sub_status=?,note=?,date_modified=now(), user_update=? where id=?";

		Connection conn=null;
		PreparedStatement stmt=null;
		String formattedNote=note;
		if (formattedNote!=null && formattedNote.length()>500){
			formattedNote=formattedNote.substring(0,500);
		}
		String formattedDestHvFqdn=destHvFqdn;
		if (formattedDestHvFqdn!=null && formattedDestHvFqdn.length()>100){
			formattedDestHvFqdn=formattedDestHvFqdn.substring(0,100);
		}
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setString(1, formattedDestHvFqdn);
			stmt.setString(2, (status==null?null:status.toString()));
			stmt.setString(3, (subStatus==null?null:subStatus.toString()));
			stmt.setString(4, formattedNote);
			stmt.setString(5, updateUser);
			stmt.setInt(6, id);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update vms techrefresh status."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}

	}

	public void deleteVM(Integer id) throws Exception{
		if (id==null){
			return;
		}
		String deleteSql="delete from reparo_techrefresh_vm where id=?";

		Connection conn=null;
		PreparedStatement stmt=null;
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(deleteSql);
			stmt.setInt(1, id);
			stmt.execute();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to delete techrefresh vm"+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}


	}

	public EntityResult getTobeNotifiedTechrefreshVM(int notifyInDays,
			String vmMigratePath) throws Exception{
		//String where="date_scheduled<=? and date_notified is null and migration_path=? and status=? ";
		//date_notified is null will cover newly scheduled VMs that need to be notified
		//DATE_ADD(date_notified, INTERVAL ? DAY)<=now() will cover any VMs where it is more than 'notifyInDays' and no further notification
		//is sent out
		String where="(date_notified is null or DATE_ADD(date_notified, INTERVAL ? DAY)<=now()) and migration_path=? and status=? ";
		Object[] params=new Object[3];
		params[0]=notifyInDays;
		params[1]=vmMigratePath;
		params[2]=TechrefreshStatus.Status.Scheduled.toString();
		return this.searchVM(where, null,null, params);
	}

	public EntityResult getPendingTechrefreshVM(
			String vmMigratePath, int sCHEDULEBATCHSIZE,String[] racks) throws Exception {
		Object[] params=null;
		StringBuffer where=new StringBuffer();
		where.append("migration_path=? and status =?");

		if (racks !=null && racks.length>0){
			params=new Object[3+racks.length];
		}else{
			params=new Object[3];
		}
		params[0]=vmMigratePath;
		params[1]=TechrefreshStatus.Status.Pending.toString();
		int i=2,j=0;

		if (params.length>3){
			where.append(" and src_rack_id in (");
			for (String aRack:racks){
				where.append("?");
				if (++j<racks.length){
					where.append(",");
				}
				params[i++]=aRack;
			}
			where.append(")");
		}
		String limit="0,?";


		params[i]=sCHEDULEBATCHSIZE;
		return this.searchVM(where.toString(),null, limit, params);
	}

	public void scheduleVMToTechrefresh(Integer id, Date scheduledDate) throws Exception{
		if (id==null){
			return;
		}
		String updateSql="update reparo_techrefresh_vm set date_scheduled=?,status=?,date_modified=now() where id=?";

		Connection conn=null;
		PreparedStatement stmt=null;
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setTimestamp(1, new java.sql.Timestamp(scheduledDate.getTime()));
			stmt.setString(2, TechrefreshStatus.Status.Scheduled.toString());
			stmt.setInt(3, id);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update vms techrefresh status to scheduled."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
	}

	public void updateVMTechrefreshNotified(Integer id)  throws Exception{
		if (id==null){
			return;
		}
		String updateSql="update reparo_techrefresh_vm set date_notified=now(),date_modified=now() where id=?";

		Connection conn=null;
		PreparedStatement stmt=null;
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setInt(1, id);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update vms techrefresh status to scheduled."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}

	}

	public void assignVMBatchNum(String batchId, String tenants,String newStatus,
			String migrationPath) throws Exception{
		Connection conn=null;
		PreparedStatement stmt=null;
		String updateSql="update reparo_techrefresh_vm set batch_id=?, status=?, date_scheduled=now() where batch_id is null and tenants=? and migration_path=?";
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setString(1, batchId);
			stmt.setString(2, newStatus);
			stmt.setString(3, tenants);
			stmt.setString(4, migrationPath);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to assign techrefresh batch id to vms."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}

	}

	public String createTechrefreshBatch(String tenants, String migrationPath,String currentStep,String nextStep, Date nextStepDateScheduled) throws Exception {
		Connection conn=null;
		PreparedStatement stmt=null;
		String insertSql="insert into reparo_techrefresh_batch(batch_id,tenants,migration_path,date_created,date_modified,"
				+ "cur_step,cur_step_date_started,next_step,next_step_date_scheduled,cur_step_num_of_notification,total_num_of_notification) "+
				"values(?,?,?,?,?,?,?,?,?,?,?)";
		try {
			Date now=new Date();
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(insertSql);
			String batchId= generateBatchId(migrationPath);
			stmt.setString(1, batchId);
			stmt.setString(2, tenants);
			stmt.setString(3, migrationPath);
			stmt.setTimestamp(4,  new java.sql.Timestamp(now.getTime()));
			stmt.setTimestamp(5,  new java.sql.Timestamp(now.getTime()));
			stmt.setString(6, currentStep);
			stmt.setTimestamp(7, new java.sql.Timestamp(now.getTime()));
			stmt.setString(8, nextStep);
			if(nextStepDateScheduled !=null){
				stmt.setTimestamp(9, new java.sql.Timestamp(nextStepDateScheduled.getTime()));
			}else{
				stmt.setTimestamp(9, null);
			}
			stmt.setInt(10, 0);
			stmt.setInt(11, 0);
			stmt.execute();
			return batchId;
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to add new techrefresh batch."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}

	}

	private String generateBatchId(String migrationPath) {
		//hashkey
		return org.apache.commons.codec.digest.DigestUtils.md5Hex(migrationPath+new Date().getTime());
	}

	public EntityResult searchBatch(String where, String limit, Object[] params) throws Exception {
		String[] keys={"batch_id","tenants","migration_path","date_created","date_modified","date_notified","cur_step","next_step","cur_step_date_started",
				"next_step_date_scheduled","cur_step_num_of_notification","total_num_of_notification"};
		StringBuffer sql=new StringBuffer();

		String findSql="select * from reparo_techrefresh_batch";
		sql.append(findSql);
		if (where!=null){
			sql.append(" where ").append(where);
		}
		if (limit !=null){
			sql.append(" limit ").append(limit);
		}
		try {
			return DBAccess.query(createEntityResultHandler("techrefreshbatch", keys, "batch_id"), sql.toString(), params == null ? new Object[0] : params);
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to query techrefresh batch"+e.getMessage());
			throw e;
		}
	}

	private ResultSetHandler<EntityResult> createEntityResultHandler(final String entityName, final String[] keys, final String idField) {
		return new ResultSetHandler<EntityResult>() {
			@Override
			public EntityResult handle(ResultSet rs) throws SQLException {
				EntityResult result = new EntityResult();
				Entity vm =null;
				try {
					while(rs.next()){
						vm=EntityBuilder.buildFromRS(entityName, rs, keys, idField);
						result.appendResult(vm);
					}
					return result;
				} catch (Exception e) {
					throw new SQLException(e);
				}
			}
		};
	}

	public void updateBatchStatus(String batchId, String currentStep, String nextStep, Date nextStepDate) throws Exception {
		Connection conn=null;
		PreparedStatement stmt=null;

		String updateSql="update reparo_techrefresh_batch set date_modified=now(),"
				+ "cur_step=?,next_step=?,cur_step_date_started=now(),next_step_date_scheduled=?,cur_step_num_of_notification=0"
				+ " where batch_id = ?";
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setString(1, currentStep);
			stmt.setString(2, nextStep);
			if (nextStepDate !=null){
				stmt.setTimestamp(3,  new java.sql.Timestamp(nextStepDate.getTime()));
			}else{
				stmt.setTimestamp(3,  null);
			}
			stmt.setString(4, batchId);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update techrefresh status."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}

	}

	public void updateBatchNotificationCount(String batchId) throws Exception{
		Connection conn=null;
		PreparedStatement stmt=null;

		String updateSql="update reparo_techrefresh_batch set date_modified=now(),date_notified=now(),"
				+ "cur_step_num_of_notification=cur_step_num_of_notification+1,total_num_of_notification=total_num_of_notification+1"
				+ " where batch_id = ?";
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setString(1, batchId);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update techrefresh batch notification status."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
	}

	public void updateVMTechrefreshJob(String id,String jobId,String subStatus) throws Exception{
		if (id==null){
			return;
		}
		String updateSql="update reparo_techrefresh_vm set sub_status=?,current_job=?, current_job_count=IFNULL(current_job_count,0)+1, date_modified=now() where id=?";

		Connection conn=null;
		PreparedStatement stmt=null;
		String formattedJobId=jobId;
		if (formattedJobId!=null && formattedJobId.length()>500){
			formattedJobId=formattedJobId.substring(0,500);
		}
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setString(1, subStatus);
			stmt.setString(2, formattedJobId);
			stmt.setString(3, id);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update vms techrefresh job status."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}

	}

	public void clearVMTechrefreshJob(Integer id) throws Exception{
		if (id==null){
			return;
		}
		String updateSql="update reparo_techrefresh_vm set current_job=null, current_job_count=0, date_modified=now() where id=?";

		Connection conn=null;
		PreparedStatement stmt=null;

		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setInt(1, id);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to clean up vms techrefresh job."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
	}

	public void updateBatchAck(String batchId,String uname) throws Exception {
		Connection conn=null;
		PreparedStatement stmt=null;

		String updateSql="update reparo_techrefresh_batch set date_ack=now(), user_ack=? where batch_id=?";
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setString(1, uname);
			stmt.setString(2, batchId);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update techrefresh status."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
		
	}
	
	public Map<String, Integer> getVmCountByMigrationPath() throws Exception {
		Map<String, Integer> result = new HashMap<String, Integer>();
		Connection conn=null;
		PreparedStatement stmt=null;
		ResultSet rs=null;
		String findSql="select migration_path,count(*) from reparo_techrefresh_vm group by migration_path";
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(findSql);
			rs=stmt.executeQuery();
			while (rs.next()) {
				result.put(rs.getString(1), rs.getInt(2));
			}

		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure querying techrefresh vm count group by migration path: "+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try {
				if (rs!=null)
					rs.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
		return result;
	}
	
	public Map<String, Integer> getVmCountByMigrationStatus(String migrationpath) throws Exception {
		Map<String, Integer> result = new HashMap<String, Integer>();
		Connection conn=null;
		PreparedStatement stmt=null;
		ResultSet rs=null;
		String findSql=null;
		if (migrationpath==null){
			findSql="select status,count(*) from reparo_techrefresh_vm group by status";
		}else{
			findSql="select status,count(*) from reparo_techrefresh_vm where migration_path='"+ migrationpath+"' group by status";
		}
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(findSql);
			rs=stmt.executeQuery();
			while (rs.next()) {
				result.put(rs.getString(1), rs.getInt(2));
			}

		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure querying techrefresh vm count group by status: "+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try {
				if (rs!=null)
					rs.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
		return result;
	}

	public void updateVMTechrefreshScheduledDate(Long id,
			Date newScheduledDate,String updateUser) throws Exception{
		if (id==null){
			return;
		}
		String updateSql="update reparo_techrefresh_vm set date_scheduled=?,date_modified=now(), user_update=? where id=?";

		Connection conn=null;
		PreparedStatement stmt=null;
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setDate(1, new java.sql.Date(newScheduledDate.getTime()));
			stmt.setString(2, updateUser);
			stmt.setLong(3, id);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update vms techrefresh scheduled date."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
	}

	public void updateBatchTechrefreshScheduledDate(String batchId,
			Date newScheduledDate) throws Exception{
		Connection conn=null;
		PreparedStatement stmt=null;

		String updateSql="update reparo_techrefresh_batch set date_modified=now(),next_step_date_scheduled=? "
				+ " where batch_id = ?";
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(updateSql);
			stmt.setDate(1, new java.sql.Date(newScheduledDate.getTime()));
			stmt.setString(2, batchId);
			stmt.executeUpdate();
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure to update techrefresh batch next step scheduled date."+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(this, se, "Failure closing DB connection");
			}
		}
		
	}

}
