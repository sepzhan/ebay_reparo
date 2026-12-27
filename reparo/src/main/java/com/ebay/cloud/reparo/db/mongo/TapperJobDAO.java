package com.ebay.cloud.reparo.db.mongo;

import java.util.List;

import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.Key;
import org.mongodb.morphia.query.Query;
import org.mongodb.morphia.query.UpdateOperations;

import com.ebay.cloud.reparo.util.LOG;
import com.mongodb.MongoException;
import com.mongodb.WriteResult;

public class TapperJobDAO {
	private Datastore m_ds = null;

	private TapperJobDAO() throws MongoException {
		// Initialize the datastore with the morphia entities for this DAO
		m_ds = MongoDaoManager.instance().getDs();
	}

	private static class Instance {
		private static final TapperJobDAO INSTANCE = new TapperJobDAO();
	}

	public static TapperJobDAO getInstance() {
		return Instance.INSTANCE;
	}

	public static synchronized Boolean isMongoDBAvailable() {
		return getInstance() != null;
	}

	/**
	 * Updates a TapperJobDo instance
	 * 
	 * @param job
	 */

	public void update(TapperJobDo job) {
		m_ds.merge(job);
	}

	/**
	 * Creates a TapperJobDo instance.
	 * 
	 * @param job
	 */
	public Key<TapperJobDo> create(TapperJobDo job) {
		return m_ds.save(job);
	}

	/**
	 * Deletes a TapperJobDo instance by given the id.
	 * 
	 * @param id
	 */
	public void delete(String id) {
		m_ds.delete(TapperJobDo.class, id);
	}

	/**
	 * Delete TapperJobDo instance by given the ids.
	 * 
	 * @param id
	 */
	public Integer delete(List<String> ids) {
		Query<TapperJobDo> query = m_ds.createQuery(TapperJobDo.class).filter("id in", ids);
		WriteResult wr = m_ds.delete(query);
		return wr.getN();
	}

	/**
	 * Deletes all related TapperJobDo instance by given the jobId.
	 * 
	 * @param jobId
	 */
	public void deleteByJobId(String jobId) {
		m_ds.delete(TapperJobDo.class, jobId);
	}

	/**
	 * Delete all related TapperJobDo instance by given the jobIds.
	 * 
	 * @param jobIds
	 */
	public Integer deleteByJobId(List<String> jobIds) {
		Query<TapperJobDo> query = m_ds.createQuery(TapperJobDo.class).filter("jobId in", jobIds);
		WriteResult wr = m_ds.delete(query);
		return wr.getN();
	}

	/**
	 * Finds a TapperJobDo instance given the id.
	 * 
	 * @param id
	 * @return TapperJobDo
	 */
	public TapperJobDo findJob(String id) {
		Query<TapperJobDo> q = m_ds.createQuery(TapperJobDo.class).filter("id", id);
		return q.get();
	}

	/**
	 * Finds and modify the TapperJobDo instance given the id and the field to
	 * modify. Returns null if the object is not found.
	 * 
	 * @param id
	 * @param fieldExpr
	 * @param value
	 * @return TapperJobDo
	 */
	public TapperJobDo findJobAndModify(String id, String fieldExpr, Object value) {
		return findJobAndModify(id, new String[] { fieldExpr }, new Object[] { value });
	}

	/**
	 * Finds and modify the TapperJobDo instance given the jobId and fields to
	 * modify. Returns null if the object is not found.
	 * 
	 * @param id
	 * @param fieldExprList
	 * @param valueList
	 * @return TapperJobDo
	 */
	public TapperJobDo findJobAndModify(String id, String[] fieldExprList, Object[] valueList) {
		Query<TapperJobDo> q = m_ds.createQuery(TapperJobDo.class).filter("id", id).filter("status", "WAITING");

		UpdateOperations<TapperJobDo> uo = m_ds.createUpdateOperations(TapperJobDo.class);
		for (int i = 0; i < fieldExprList.length; i++) {
			if (valueList[i] != null) {
				uo.set(fieldExprList[i], valueList[i]);
			} else {
				uo.unset(fieldExprList[i]);
				LOG.WARN(this, String.format("Field %s will be set to null: %s", fieldExprList[i], id));
			}
		}
		long start = System.currentTimeMillis();
		TapperJobDo tapperJobDo = m_ds.findAndModify(q, uo);
		LOG.INFO(this, "[findJobAndModify] [" + (System.currentTimeMillis() - start) + "ms] findJobAndModify: " + id);
		return tapperJobDo;
	}
}
