package com.ebay.cloud.reparo.db.mongo;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.Morphia;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.google.gson.Gson;
import com.mongodb.MongoClient;
import com.mongodb.MongoClientOptions;
import com.mongodb.ReadPreference;
import com.mongodb.ServerAddress;
import com.mongodb.MongoClientOptions.Builder;
import com.mongodb.MongoCredential;
public class MongoDaoManager {
	private Datastore ds;
	private MongoDaoManager() {
		try {
			//String hostNames = PaasContext.getProperty("Jobsched.v2.datastore.hostnames");
			//String dbName = PaasContext.getProperty("Jobsched.v2.datastore.database", "reparo_orch");
			//String userName = PaasContext.getProperty("Jobsched.v2.datastore.username", "reparo_orch");
			//String userPass = PaasContext.getProperty("Jobsched.v2.datastore.userpass", "reparo_orch");			
			//initialize(hostNames, dbName, userName, userPass);
			ds = null;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Initalize MongoManager failue.");
		}
	}
	private static class Instance {
		private static final MongoDaoManager INSTANCE = new MongoDaoManager();
	}
	public static MongoDaoManager instance() {
		return Instance.INSTANCE;
	}
	/*
	public void initialize(final String hostNames, final String dbName, final String userName, final String userPass) {
		try {
			String[] hostNamesArray = hostNames.split(",");
			List<ServerAddress> addresses = new ArrayList<ServerAddress>();
			for (String hostName : hostNamesArray) {
				addresses.add(new ServerAddress(hostName.trim()));
			}
			Builder options = new MongoClientOptions.Builder();
			options.connectionsPerHost(100); // default: 100
			options.connectTimeout(15000); // default: 1000*10
											// milliseconds
			// options.maxWaitTime(5000); // default: 1000 * 60 * 2
			// milliseconds
			options.socketTimeout(0);
			options.threadsAllowedToBlockForConnectionMultiplier(5000); // default
																		// is 5
			options.readPreference(ReadPreference.primaryPreferred());
			
			// options.codecRegistry(codecRegistry);
			MongoCredential credential = MongoCredential.createCredential(userName, dbName, userPass.toCharArray());
			MongoClient mongo = new MongoClient(addresses, Arrays.asList(credential), options.build());
			//alvin
			//MongoClient mongo = new MongoClient(addresses.get(0), Arrays.asList(credential));
			Morphia morphia = new Morphia();
			ds = morphia.createDatastore(mongo, dbName);
			// Index
			ds.ensureIndexes(true);
			LOG.INFO(this, "Mongo client has started with connections to: " + mongo.getAllAddress());
		} catch (Exception e) {
			String msg = String.format("Failed to create Mongo Datastore for %s:%s due to %s", hostNames, dbName,
					e.getMessage() == null ? e.toString() : e.getMessage());
			LOG.ERROR(MongoDaoManager.class, e, msg);
			throw new RuntimeException(msg);
		}
	}*/
	public boolean isEnabled() {
		return (getDs() != null);
	}
	public Datastore getDs() {
		return ds;
	}
	public String getClusterDescription() {
		if(ds!=null) {
			try {
				MongoClient mongo = ds.getMongo();
				Method method = mongo.getClass().getSuperclass().getDeclaredMethod("getCluster");
				method.setAccessible(true);
				com.mongodb.connection.Cluster cluster = (com.mongodb.connection.Cluster) method.invoke(mongo);
				return cluster.getDescription().toString();
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to get cluster description");
			}
			return ds.getMongo().getReplicaSetStatus().toString();
		}
		return null;
	}
	public String getClusterName() {
		return SchedulerManager.getClusterName();
	}
	public String getDefaultClusterName() {
		return SchedulerManager.getDefaultClusterName();
	}
	public String getHostName() {
		return PaasContext.getFQDN();
	}
	public <T> void ensureIndexes(Class<T> clazz, boolean background) {
		if(ds!=null) {
			if (clazz != null) {
				ds.ensureIndexes(clazz, background);
			} else {
				ds.ensureIndexes(background);
			}
		}
	}
}