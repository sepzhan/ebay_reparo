package com.ebay.cloud.reparo.util;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;

public class SshMgr {

	/**
	 * 
	 * @param file
	 * @param dist	the full path of , e.x. /var/tmp/network_injection.sh
	 * @param session
	 * @throws Exception
	 */
	public void uploadFile(File file, String dist, Session session) throws Exception {
		ChannelSftp channelSftp = (ChannelSftp) session.openChannel("sftp");
		channelSftp.connect();
		// channelSftp.setFilenameEncoding("gbk");
		channelSftp = (ChannelSftp) session.openChannel("sftp");
		channelSftp.connect();
		InputStream src = new FileInputStream(file);
		channelSftp.put(src, dist);
	}

	/**
	 * 
	 * @param username
	 * @param pwd
	 * @param host		fqdn or ip of machine
	 * @return
	 * @throws Exception
	 */
	public static Session getSessionByPwd(String username, String pwd, String host) throws Exception {
		JSch jsch = new JSch();
		Session session = jsch.getSession(username, host);
		java.util.Properties config = new java.util.Properties();
		config.put("StrictHostKeyChecking", "no");
		session.setConfig(config);
		session.setPassword(pwd);
		try {
			if (!session.isConnected())
				session.connect();
		} catch (Throwable t) {
			LOG.ERROR(SshMgr.class, "SSH connection to " + host + " by using " + username + " failed and start retry right now.");
			session = jsch.getSession(username, host);
			session.connect();
		}
		return session;
	}

	/**
	 * 
	 * @param session
	 * @param command
	 * @param timeout
	 * @param sudoPassword
	 * @return
	 */
	public String execRemoteCmd(final Session session, final String command, long timeout, final String sudoPassword) {
		Future<String> future = null;
		final ExecutorService executor = this.executor(timeout);
		try {
			future = executor.submit(new Callable<String>() {
				public String call() throws Exception {
					StringBuffer result = new StringBuffer();
					ChannelExec openChannel = null;
					try {
						openChannel = (ChannelExec) session.openChannel("exec");
						if (StringUtils.isBlank(sudoPassword)) 
							openChannel.setCommand(command);
						else 
							openChannel.setCommand("sudo -S -p ' ' " + command);
						
						OutputStream out=openChannel.getOutputStream();
						
						// int exitStatus = openChannel.getExitStatus();
						openChannel.connect();
						
						out.write((sudoPassword+"\n").getBytes());
						out.flush();
						
						InputStream in = openChannel.getInputStream();
						BufferedReader reader = new BufferedReader(new InputStreamReader(in));
						String tmpStr = "";
						while ((tmpStr = reader.readLine()) != null) {
							result.append(new String(tmpStr.getBytes("utf-8"), "UTF-8")).append("\n");
						}
						return result.toString();
					} catch (Exception e) {
						result.append(e.getMessage());
						return result.toString();
					} finally {
						// disconnect(openChannel, session);
					}
				}
			}); // end of submit
			return future.get(timeout, TimeUnit.SECONDS);
		} catch (Exception e) {
			return e.getMessage();
		} finally {
			if (future != null && !future.isDone()) {
				future.cancel(true);
			}
			executor.shutdownNow();
		}
	}

	private ExecutorService executor(long timeout) {
		ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, timeout, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<Runnable>());
		executor.allowCoreThreadTimeOut(true);
		return executor;
	}

	public void disconnect(ChannelExec openChannel, Session session) {
		if (openChannel != null && !openChannel.isClosed()) {
			openChannel.disconnect();
		}
		if (session != null && session.isConnected()) {
			session.disconnect();
		}
	}

	public static Session getSessionByKey(String username, String host, String keypath, String passphrase) throws Exception {
		JSch jsch = new JSch();
		Session session = jsch.getSession(username, host);
		java.util.Properties config = new java.util.Properties();
		config.put("StrictHostKeyChecking", "no");
		session.setConfig(config);
		if (StringUtils.isBlank(passphrase)) {
			jsch.addIdentity(keypath);
		} else {
			jsch.addIdentity(keypath, passphrase.getBytes());
		}
		if (!session.isConnected())
			session.connect();
		if (!session.isConnected()) {
			throw new Exception("Session for " + host + " created failed.");
		}
		return session;
	}

}
