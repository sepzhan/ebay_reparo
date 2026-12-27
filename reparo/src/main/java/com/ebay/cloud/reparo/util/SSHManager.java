package com.ebay.cloud.reparo.util;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.ebay.cloud.reparo.diagnostics.SSH;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.jcraft.jsch.Channel;
import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.ProxySOCKS5;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpException;

public class SSHManager {

    private JSch m_jsch;
    private String m_username;
    private String m_ip;
    private int m_port;
    private String m_password;
    private Session m_connection;
    // socks proxy settings
    private String m_socks_proxy_host;
    private int m_socks_proxy_port;
    

    public SSHManager(String username, String ip) {
        this(username, null, ip, 22);
    }

    public SSHManager(String username, String password, String ip) {
        this(username, password, ip, 22);
    }

    public SSHManager(String username, String password, String ip, int port) {
        m_jsch = new JSch();
        m_username = username;
        m_password = password;
        m_ip = ip;
        m_port = port;
    }

    public void setKey(final String privateKey, final String passphrase) throws Exception {
        if (StringUtils.isBlank(passphrase)) {
            m_jsch.addIdentity(privateKey);
        } else {
            m_jsch.addIdentity(privateKey, passphrase.getBytes());
        }
    }

    public void setBytesKey(String privateKey) throws JSchException{
    	if(StringUtils.isNotBlank(privateKey)){
    		m_jsch.addIdentity(m_username, privateKey.getBytes(), null, null);
    	}
    }
    public String getIP() {
        return m_ip;
    }
    
    public void setSocksProxy(String host, int port) {
    	this.m_socks_proxy_host = host;
    	this.m_socks_proxy_port = port;
    }

    public boolean login(final int timeoutsec) {
        Future<Boolean> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor((timeoutsec +1) * 1000);
        try {
            future = executor.submit(new Callable<Boolean>() {
                @Override
				public Boolean call() throws Exception {
                    return new Boolean(connect(timeoutsec));
                }
            });
            Boolean connected = future.get(timeoutsec+1, TimeUnit.SECONDS);
            if (connected) {
                return true;
            }
        } catch (Exception ex) {
            LOG.DEBUG(this, "SSH login failed [" + m_ip + "] " +
                m_username + " : " +
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        logout();
        return false;
    }

    public boolean isConnected(){
    	if(null != m_connection){
    		return m_connection.isConnected();
    	}
    	return false;
    }
    private boolean connect(int timeout) {
        try {
        	raw_connect(timeout);
            return true;
        } catch(Exception e) {
            LOG.WARN(this, "Failure connecting to host: " + 
                m_username + "@" + m_ip + " Error: " + e.getMessage());
        }
        return false;
    }

    public void raw_connect(int timeout) throws JSchException {
        m_connection = m_jsch.getSession(m_username, 
                m_ip, m_port);
        // If blank, assume using identity file (i.e. OSP SSH access)
        if (!StringUtils.isBlank(m_password)) {
            m_connection.setPassword(m_password);
        }
        if (!StringUtils.isBlank(m_socks_proxy_host)) {
        	m_connection.setProxy(new ProxySOCKS5(this.m_socks_proxy_host, this.m_socks_proxy_port));
        }
        m_connection.setConfig("StrictHostKeyChecking", "no");
        m_connection.setDaemonThread(true);
        m_connection.connect(timeout * 1000);
	}

	public SSHResponse sendCommand(final String command, final int timeoutsec) {
        return sendCommand(command, timeoutsec, false);
    }

    public SSHResponse sendCommand(final String command, final int timeoutsec, final boolean useSudo) {
        Future<SSHResponse> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeoutsec);
        try {
            future = executor.submit(new Callable<SSHResponse>() {
                @Override
                public SSHResponse call() throws Exception {
                    return sendCommand(command, useSudo);
                }
            });
            return future.get(timeoutsec, TimeUnit.SECONDS);

        } catch (Exception e) {
            LOG.WARN(this, "Failure executing ssh command '" + command +
                    "' on " + m_ip + " Error: " +
                    (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        logout();
        return null;
    }

    /**
     * send command without logout
     * @param command
     * @param timeoutsec
     * @param useSudo
     * @return
     */
    public SSHResponse sendCommandWithoutLogout(final String command, final int timeoutsec, final boolean useSudo) {
        Future<SSHResponse> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeoutsec);
        try {
            future = executor.submit(new Callable<SSHResponse>() {
                @Override
                public SSHResponse call() throws Exception {
                    return sendCommand(command, useSudo);
                }
            });
            return future.get(timeoutsec, TimeUnit.SECONDS);

        } catch (Exception e) {
            LOG.WARN(this, "Failure executing ssh command '" + command +
                    "' on " + m_ip + " Error: " +
                    (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        
        return null;
    }
    
    private SSHResponse sendCommand(String command, boolean useSudo) {
        if (m_connection == null) {
        	if(!connect(BMC.CONNECT_TIMEOUT)) {
        		LOG.WARN(this, "Failure to process SSH command (" + command + "): connection closed");
                return null;
        	}
        }
        StringBuilder outputBuffer = new StringBuilder();
        Channel channel = null;
        InputStream commandOutput = null;
        ByteArrayOutputStream errorStream = new ByteArrayOutputStream();
        try {
        	synchronized (m_connection) {
        		channel = m_connection.openChannel("exec");
                if (!useSudo) {
                    ((ChannelExec) channel).setCommand(command);
                } else {
                    ((ChannelExec) channel).setCommand("sudo -S -p '' " + command);
                }

                ((ChannelExec) channel).setErrStream(errorStream);

                channel.connect();
                if (useSudo) {
                    OutputStream out = channel.getOutputStream();
                    out.write((this.m_password + "\n").getBytes());
                    out.flush();
                }
                commandOutput = channel.getInputStream();
        		int readByte = commandOutput.read();
        		while(readByte != 0xffffffff) {
        			outputBuffer.append((char)readByte);
        			readByte = commandOutput.read();
        		}
        		String errorOutput = errorStream.toString();
				// make sure the remote execution has completed (exec channel
				// has closed)
				while (false == channel.isClosed()) {
					try {
						Thread.sleep(100);
					} catch (InterruptedException ex) {
					}
				}
        		return new SSHResponse(outputBuffer.toString(), channel.getExitStatus(),errorOutput);
        	}
        } catch(Exception e) {
            LOG.WARN(this, "Failure to process SSH command (" + command + "):" + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            try {
                if (commandOutput != null) {
                    commandOutput.close();
                }
            } catch (Exception co) {
                // ignore
            }

            try{
                errorStream.close();
            }catch(Exception ex){
                //ignore
            }

            try {
                if (channel != null) {
                    channel.disconnect();
                }
            } catch (Exception ce) {
                LOG.WARN(this, "Failure disconnecting SSH channel:" + ce.getMessage());
            }
        }
        return null;
    }
    
    
    public SSHResponse uploadFile(final String srcpath, final String name, 
        final String dstdir, final int timeoutsec) {
        Future<SSHResponse> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeoutsec);
        try {
            future = executor.submit(new Callable<SSHResponse>() {
                @Override
				public SSHResponse call() throws Exception {
                    return uploadFile(srcpath, name, dstdir);
                }
            });
            return future.get(timeoutsec, TimeUnit.SECONDS);

        } catch (Exception e) {
            LOG.WARN(this, "Failure uploading file '" + srcpath + "/" + name + 
                "' on " + m_ip + " Error: " +
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        logout();
        return null;
    }

    public SSHResponse uploadFile(String srcpath, String name, String dstdir) {
        if (m_connection == null) {
            LOG.WARN(this, "Failure to upload file '" + srcpath + "/" + name + 
                "' connection closed");
            return null;
        }

        StringBuilder outputBuffer = new StringBuilder();
        Channel channel = null;
        InputStream fis = null;
        try {
        	synchronized (m_connection) {
        		channel = m_connection.openChannel("sftp");
                channel.connect();
                if (dstdir != null) {
                    try {
                        ((ChannelSftp)channel).cd(dstdir);
                    } catch (SftpException e) {
                        ((ChannelSftp)channel).mkdir(dstdir);
                        ((ChannelSftp)channel).cd(dstdir);
                    }
                }

                fis = new FileInputStream(srcpath);
                ((ChannelSftp)channel).put(fis, name);
                outputBuffer.append("sftp://").append(m_ip);
                outputBuffer.append("/").append(dstdir);
                outputBuffer.append("/").append(name);
                return new SSHResponse(outputBuffer.toString(), channel.getExitStatus());
            }
        } catch (Exception ex) {
            LOG.WARN(this, "Failure uploading file: " + ex.getMessage());
            return null;
        } finally {
            try {
                if (fis != null) {
                    fis.close();
                }
            } catch (Exception ioex) {
                LOG.WARN(this, "Failure closing file stream:" + ioex.getMessage());
            }

            try {
                if (channel != null) {
                    ((ChannelSftp)channel).exit();
                    channel.disconnect();
                }
            } catch (Exception ce) {
                LOG.WARN(this, "Failure disconnecting SSH channel:" + ce.getMessage());
            }
        }
    }

    public void logout() {
        if (m_connection == null) {
            return;
        }
        Future<Void> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(1000);
        try {
            future = executor.submit(new Callable<Void>() {
                @Override
				public Void call() throws Exception {
                    disconnect();
                    return null;
                }
            });
            future.get(1, TimeUnit.SECONDS);
        } catch (Exception ex) {
            LOG.DEBUG(this, "SSH disconnect failed [" + m_ip + "] " +
                m_username + " : " +
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
    }

    public void disconnect() {
        try {
            if (m_connection != null) {        
                m_connection.disconnect();
                m_connection = null;
            }
        } catch (Exception e) {
            //ignore
        }
    }

    public class SSHResponse {
        private int m_exitStatus;
        private String m_response;
        private String m_error_message;

        public SSHResponse(String response, int exitStatus) {
            m_response = response;
            m_exitStatus = exitStatus;
            m_error_message="";
        }

        public SSHResponse(String response, int exitStatus,String errorMssage) {
            m_response = response;
            m_exitStatus = exitStatus;
            m_error_message=errorMssage;
        }

        public int getExitStatus() {
            return m_exitStatus;
        }

        public boolean exitSuccessful() {
            return (m_exitStatus == 0);
        }

        public String getResponse() {
            return m_response;
        }

        public String getErrorMessage() {
            return m_error_message;
        }

        @Override
		public String toString() {
            String finalResponse = m_response;
            finalResponse += StringUtils.isNotBlank(m_error_message) ?  "ERROR : "+ m_error_message:"";
            return (StringUtils.isNotBlank(finalResponse) ? finalResponse.trim(): "{no response}") +
                " [" + m_exitStatus + "]";
        }
    }
}
