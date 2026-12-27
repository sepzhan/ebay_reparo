package com.ebay.cloud.reparo.ipmi;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.StringBuilder;
import java.net.InetAddress;
import java.util.List;
import java.text.DecimalFormat;

import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import com.veraxsystems.vxipmi.api.async.ConnectionHandle;
import com.veraxsystems.vxipmi.api.sync.IpmiConnector;
import com.veraxsystems.vxipmi.coding.commands.IpmiVersion;
import com.veraxsystems.vxipmi.coding.commands.PrivilegeLevel;
import com.veraxsystems.vxipmi.coding.commands.ResponseData;
import com.veraxsystems.vxipmi.coding.commands.chassis.GetChassisStatus;
import com.veraxsystems.vxipmi.coding.commands.chassis.GetChassisStatusResponseData;
import com.veraxsystems.vxipmi.coding.commands.sdr.GetSdr;
import com.veraxsystems.vxipmi.coding.commands.sdr.GetSdrResponseData;
import com.veraxsystems.vxipmi.coding.commands.sdr.GetSensorReading;
import com.veraxsystems.vxipmi.coding.commands.sdr.GetSensorReadingResponseData;
import com.veraxsystems.vxipmi.coding.commands.sdr.GetSdrRepositoryInfo;
import com.veraxsystems.vxipmi.coding.commands.sdr.GetSdrRepositoryInfoResponseData;
import com.veraxsystems.vxipmi.coding.commands.sdr.ReserveSdrRepository;
import com.veraxsystems.vxipmi.coding.commands.sdr.ReserveSdrRepositoryResponseData;
import com.veraxsystems.vxipmi.coding.commands.sdr.record.CompactSensorRecord;
import com.veraxsystems.vxipmi.coding.commands.sdr.record.FullSensorRecord;
import com.veraxsystems.vxipmi.coding.commands.sdr.record.ManagementControllerConfirmationRecord;
import com.veraxsystems.vxipmi.coding.commands.sdr.record.RateUnit;
import com.veraxsystems.vxipmi.coding.commands.sdr.record.ReadingType;
import com.veraxsystems.vxipmi.coding.commands.sdr.record.SensorRecord;
import com.veraxsystems.vxipmi.coding.payload.CompletionCode;
import com.veraxsystems.vxipmi.coding.payload.lan.IPMIException;
import com.veraxsystems.vxipmi.coding.protocol.AuthenticationType;
import com.veraxsystems.vxipmi.coding.security.CipherSuite;
import com.veraxsystems.vxipmi.common.TypeConverter;


public class IPMIManager {
    private static IPMIManager s_instance = null;
    private static Initializable s_initializable = null;

	private static final int MAX_REPO_RECORD_ID = 65535;
	private static final int INITIAL_CHUNK_SIZE = 8;
	private static final int CHUNK_SIZE = 64;
	private static final int HEADER_SIZE = 5;
	private static final int MAX_FAILURES = 2;
    private static DecimalFormat df = new DecimalFormat("#.##");

    public static final int STATUS_TIMEOUT = PaasContext.getIntProperty("ipmi.status.timeout", 30);

    private IpmiConnector m_connector = null;

    public static IPMIManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(IPMIManager.class, Thread.currentThread().getStackTrace(),
                "IPMI manager is not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(IPMIManager ipmiManager) {
        s_instance = ipmiManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    try {
                        s_instance = new IPMIManager();
                    } catch (Exception e) {
                        LOG.ERROR(IPMIManager.class, e,
                            "Failure initializing IPMI manager.");
                        throw new RuntimeException("Can't init IPMI Manager", e);
                    }
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                    if (s_instance != null) {
                        s_instance.shutdown();
                    }
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        return s_initializable;
    }

    public IPMIManager() throws Exception {
        // Create the connector, specify port that will be used to communicate
        // with the remote host. The UDP layer starts listening at this port, so
        // no 2 connectors can work at the same time on the same port.
        m_connector = new IpmiConnector(0);
        LOG.INFO(this, "IPMIManager initialized.");
    }

    public void shutdown() {
        // Close connection manager and release the listener port.
        if (m_connector != null) {
            m_connector.tearDown();
        }
        LOG.INFO(this, "IPMI connection manager closed");
    }

    public IpmiConnector getConnector() {
        return m_connector;
    }

    public FaultReport.STATUS status(final FaultReport report, 
        final String ip, final String vendor) {
        if (StringUtils.isBlank(ip) || "0.0.0.0".equals(ip)) {
            report.addFault(FaultReport.FAULT.LOMIP, 
                "ipmi_failure", "No LOM IP.",
                "No BMC/iLOM IP address associated with asset.");
            return FaultReport.STATUS.DOWN;
        } else if (StringUtils.isBlank(vendor)) {
            report.addFault(FaultReport.FAULT.LOMIP, 
                "ipmi_failure", "No Asset Vendor.",
                "No vendor associated with asset.");
            return FaultReport.STATUS.DOWN;
        }

        report.addStatus("ipmi_ipaddress", ip);
        report.addDetails("IPMI LOM " + ip);

        Future<FaultReport.STATUS> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(STATUS_TIMEOUT * 1000);
        try {
            future = executor.submit(new Callable<FaultReport.STATUS>() {
                public FaultReport.STATUS call() throws Exception {
                    return getStatus(report, ip, vendor);
                }
            });
            return future.get(STATUS_TIMEOUT, TimeUnit.SECONDS);
        } catch(Exception e) {
        	StringWriter sw = new StringWriter();
			PrintWriter pw = new PrintWriter(sw);
			StringBuffer tmp = sw.getBuffer();
			tmp.append('\n');
			e.printStackTrace(pw);
			LOG.INFO(this, "check ipmi status failed for lomip ["+ip+"],reason "+tmp);
        	report.addFault(FaultReport.FAULT.IPMI, 
                    "ipmi_failure", "IPMI status failed [" + ip + "] ", "IPMI status failed [" + ip + "] ");
            report.addStatus("ipmi_failure", "IPMI status failed [" + ip + "] ");
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return FaultReport.STATUS.WARNING;
    }

    private FaultReport.STATUS getStatus(final FaultReport report, 
        final String ip, final String vendor) {
        ConnectionHandle handle = null;
        try {
            // Try the cloudmanager login first.  
            // On failure, try the console and lastly the factory default.
            handle = startSession(ip, 
                PaasContext.getProperty("ipmi.console.username"),
                PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), ip));
            LOG.DEBUG(this, "Console IPMI session created");
            report.addStatus("ipmi_user", PaasContext.getProperty("ipmi.console.username"));
        } catch (Exception ose) {
            try {
                handle = startSession(ip, 
                    PaasContext.getProperty("ipmi.username"),
                    PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), ip));
                LOG.DEBUG(this, "Production IPMI session created");
                report.addStatus("ipmi_user", PaasContext.getProperty("ipmi.username"));
            } catch (Exception cse) {
                try {
                    if (PaasContext.getProperty("ipmi.factory." + vendor.toLowerCase() + ".username") != null) {
                        String duser = PaasContext.getProperty("ipmi.factory." + vendor.toLowerCase() + ".username");
                        String dpwd = PaasContext.getProperty("ipmi.factory." + vendor.toLowerCase() + ".password");
                        handle = startSession(ip, duser, dpwd);
                        LOG.DEBUG(this, "Prep " + vendor + " IPMI session created");
                        report.addStatus("ipmi_user", duser);
                    } else {
                        handle = startSession(ip, 
                            PaasContext.getProperty("ipmi.factory.hp.username"),
                            PaasContext.getProperty("ipmi.factory.hp.password"));
                        LOG.DEBUG(this, "Prep " + vendor + " IPMI session created (using HP)");
                        report.addStatus("ipmi_user", PaasContext.getProperty("ipmi.factory.hp.username"));
                    }
                } catch (Exception dse) {
                    report.addStatus("ipmi_failure", "IPMI login failed [" + ip + "].");
                    report.addFault(FaultReport.FAULT.IPMI, 
                  "ipmi_failure",  "IPMI login failed [" + ip + "].",  "IPMI login failed [" + ip + "]."+dse.getMessage());
                  return FaultReport.STATUS.DOWN;
                }
            }
        }

        try {

            // Send some message and read the response
            GetChassisStatusResponseData rd = (GetChassisStatusResponseData)m_connector
                .sendMessage(handle, new GetChassisStatus(IpmiVersion.V20, 
                    handle.getCipherSuite(),
                    AuthenticationType.RMCPPlus));
            LOG.INFO(this, "rd is null "+(null == rd?"yes":"no"));
            boolean chassisFailure = !rd.isPowerOn() && !rd.coolingFaultDetected() &&
                !rd.driveFaultDetected();
            Entity chassis = new Entity(Entity.IPMI_SERVICE, "IPMI", "Chassis Status");
            chassis.set("status", !chassisFailure ? "Ok" : "Fault");
            chassis.set("reading", (rd.isPowerOn() ? 
                (rd.coolingFaultDetected() ? "Cooling Fault" :
                    (rd.driveFaultDetected() ? "Drive Fault" : "Power ON"))
                        : "Power OFF"));
            report.addStatus("ipmi_power", Boolean.toString((rd.isPowerOn() && 
                !rd.coolingFaultDetected() && !rd.driveFaultDetected())));

            report.addChild("ipmi", chassis);
            if (chassisFailure) {
                final String fault = "IPMI Chassis failure " + chassis.get("reading") + ".";
                report.addFault(!rd.isPowerOn() ? 
                    FaultReport.FAULT.POWEROFF : FaultReport.FAULT.IPMI, 
                    "ipmi_failure", fault, fault);
            }
            boolean sensorsok = retrieveSensors(handle, report, vendor, chassisFailure);
            if (chassisFailure) {
                return FaultReport.STATUS.DOWN;
            }
            report.addDetails("IPMI power check ok and sensors " + (sensorsok ? "ok" : "warning!"));
            return FaultReport.STATUS.OK;

        } catch (Exception ex) {
        	StringWriter sWriter = new StringWriter();
        	PrintWriter printWriter = new PrintWriter(sWriter);
        	StringBuffer swBuffer = sWriter.getBuffer();
        	ex.printStackTrace(printWriter);
        	swBuffer.append("\n");
            String fault = "Failure retrieving IPMI status [" + ip + "]: ";
            LOG.INFO(this, "IPMI check failure ,"+swBuffer.toString());
            if (ex.getMessage().indexOf("Rakp1Waiting") >= 0) {
                fault += "Failure authenticating.";
                report.addFault(FaultReport.FAULT.IPMI, 
                    "ipmi_failure", "IPMI authentication failure.", fault);
            } else {
                fault += ex.getMessage();
                report.addFault(FaultReport.FAULT.IPMI, 
                    "ipmi_failure", "IPMI read failure.", fault);
            }
            LOG.ERROR(this, fault);
        } finally {
            close(handle);
        }

        return FaultReport.STATUS.DOWN;
    }

    public void close(ConnectionHandle handle) {
        try {
            if (handle != null) {
                // Close the session
                m_connector.closeSession(handle);
                // Close the connection
                m_connector.closeConnection(handle);
            }
        } catch (Exception ce) {
            LOG.WARN(this, ce, "IPMI teardown fault");
        }
    }

    public ConnectionHandle startSession(final String ip, final String username,
        final String password) throws Exception {

        // Create the connection and get the handle, specify IP address or hostname
        // of the remote host. The connection is being registered in ConnectionManager,
        // the handle will be needed to identify it among other connections
        // (target IP address isn't enough, since we can handle multiple connections 
        // to the same host)
        ConnectionHandle handle = m_connector.createConnection(InetAddress.getByName(ip));
        LOG.DEBUG(this, "IPMI connection handle created for " + ip);
        try {
            // Get available cipher suites list via getAvailableCipherSuites and
            // pick one of them that will be used further in the session.
            CipherSuite cs = null;
            List<CipherSuite> suites = m_connector.getAvailableCipherSuites(handle);
            if (suites.size() > 3) {
                cs = suites.get(3);
            } else if (suites.size() > 2) {
                cs = suites.get(2);
            } else if (suites.size() > 1) {
                cs = suites.get(1);
            } else {
                cs = suites.get(0);
            }

            // Provide chosen cipher suite and privilege level to the remote host.
            // From now on, your connection handle will contain these information.
            m_connector.getChannelAuthenticationCapabilities(handle, cs, PrivilegeLevel.User);

            // Start the session, provide username and password
            m_connector.openSession(handle, username, password, null);

            GetSdrRepositoryInfoResponseData srd = (GetSdrRepositoryInfoResponseData)m_connector
                .sendMessage(handle, new GetSdrRepositoryInfo(IpmiVersion.V20,
                cs, AuthenticationType.RMCPPlus));
            LOG.DEBUG(this, "SDR Version " + srd.getSdrVersion() + 
                " recordCount: " + srd.getRecordCount() + 
                " reserveSupported: " + srd.isReserveSupported());
            return handle;
        } catch (Exception e) {
        	StringWriter sWriter = new StringWriter();
        	PrintWriter printWriter = new PrintWriter(sWriter);
        	StringBuffer sbBuffer = sWriter.getBuffer();
        	e.printStackTrace(printWriter);
        	sbBuffer.append("\n");
        	LOG.INFO(this, "check handle error :"+e.getMessage()+","+sbBuffer.toString());
            close(handle);
            throw e;
        }
    }

	private boolean retrieveSensors(ConnectionHandle handle, final FaultReport report, 
        final String vendor, boolean chassisFailure) {

		// Id 0 indicates first record in SDR. Next IDs can be retrieved from
		// records - they are organized in a list and there is no BMC command to
		// get all of them.
	    int nextRecId = 0;

		// Some BMCs allow getting sensor records without reservation, so we try
		// to do it that way first
		int reservationId = 0;
		int lastReservationId = -1;
        boolean failed = false;
        boolean sensorFailure = false;

        try {
            // HP iLo 2 does not allow reservationless BMC calls
            if ("hp".equals(vendor.toLowerCase())) {
                reservationId = ((ReserveSdrRepositoryResponseData)
                    m_connector.sendMessage(handle, 
                    new ReserveSdrRepository(IpmiVersion.V20, handle.getCipherSuite(), 
                    AuthenticationType.RMCPPlus))).getReservationId();
                LOG.DEBUG(this, "HP reservation: " + reservationId);
            }

            // We get sensor data until we encounter ID = 65535 which means that
            // this record is the last one.
            int failures = 0;
            while (!failed && nextRecId < MAX_REPO_RECORD_ID) {

                try {
                    // Populate the sensor record and get ID of the next record in
                    // repository (see #getSensorData for details).
                    GetSdrResponseData data = getSensorData(handle, reservationId, nextRecId);
                    nextRecId = data.getNextRecordId();
			        SensorRecord record = SensorRecord.populateSensorRecord(data.getSensorRecordData());
                    int recordReadingId = -1;

                    // We check if the received record is either FullSensorRecord or
                    // CompactSensorRecord, since these types have readings
                    // associated with them (see IPMI specification for details).
                    if (record instanceof FullSensorRecord) {
                        FullSensorRecord r = (FullSensorRecord) record;
                        recordReadingId = TypeConverter.byteToInt(r.getSensorNumber());
                        Entity fe = new Entity(Entity.IPMI_SERVICE, "IPMI", 
                            r.getEntityId() + " " + r.getName());
                        if (!getFullSensorStatus(fe, handle, r, recordReadingId, 
                            r.getLowerCriticalThreshold(), r.getUpperCriticalThreshold()) &&
                            !ignoreSensor(r.getName())) {
                            sensorFailure = true;
                            report.addDetails("IPMI Sensor " +
                                r.getEntityId() + " " +
                                r.getName() + " status " +
                                fe.get("status") + " reading " +
                                fe.get("reading"));
                        }
                        report.addChild("ipmi", fe);
    
                    } else if (record instanceof CompactSensorRecord) {
                        CompactSensorRecord r = (CompactSensorRecord) record;
                        // Failure reading sensor data, ignore
                        if (!"NM Capability".equals(r.getName())) {
                            recordReadingId = TypeConverter.byteToInt(r.getSensorNumber());
                            Entity ce = new Entity(Entity.IPMI_SERVICE, "IPMI", 
                                r.getEntityId() + " " + r.getName());
                            if (!getCompactSensorStatus(ce, handle, r, recordReadingId) &&
                                !ignoreSensor(r.getName())) {
                                sensorFailure = true;
                                report.addDetails("IPMI Sensor " +
                                    r.getEntityId() + " " +
                                    r.getName() + " status " +
                                    ce.get("status") + " reading " +
                                    ce.get("reading"));
                            }
                            report.addChild("ipmi", ce);
                        }
                    } else if (record instanceof ManagementControllerConfirmationRecord) {
                        ManagementControllerConfirmationRecord r = (ManagementControllerConfirmationRecord) record;
                        String ipmirev = "IPMI Firmware " +
                            r.getFirmwareRevision1() + "." + r.getFirmwareRevision2() + 
                            " ProductID " + r.getProductId() +
                            " MfgID " + r.getManufacturerId() +
                            " DeviceID " + r.getDeviceId() + " Rev " + r.getDeviceRevision();
                        report.addStatus("ipmi_firmware", ipmirev);
                        report.addDetails(ipmirev);
                    }
			    } catch (IPMIException ex) {
                    failures++;
                    if (failures > MAX_FAILURES) {
                        failed = true;
                    }
				    // If getting sensor data failed, we check if it already failed
				    // with this reservation ID.
				    if (lastReservationId == reservationId)
					    throw ex;
				    lastReservationId = reservationId;

				    // If the cause of the failure was canceling of the
				    // reservation, we get new reservationId and retry. This can
				    // happen many times during getting all sensors, since BMC can't
				    // manage parallel sessions and invalidates old one if new one
				    // appears.
				    reservationId = ((ReserveSdrRepositoryResponseData)m_connector
						    .sendMessage(handle, new ReserveSdrRepository(
								IpmiVersion.V20, handle.getCipherSuite(), 
                                AuthenticationType.RMCPPlus)))
						    .getReservationId();
			    }
		    }
        } catch (Exception fe) {
            failed = true;
            Entity ef = new Entity(Entity.IPMI_SERVICE, "IPMI", "Sensors");
            ef.set("status", "Warn");
            ef.set("reading", "Failed reading IPMI sensors: " + fe.getMessage());
            report.addChild("ipmi", ef);
            LOG.DEBUG(this, "Failure retrieving sensor data: " + fe.getMessage());
        }

        return !chassisFailure && !sensorFailure;
	}

    private boolean ignoreSensor(String name) {
        return ("PEF Action".equals(name) ||
                "SEL Fullness".equals(name));
    }

	private boolean getFullSensorStatus(Entity e, ConnectionHandle handle, 
        FullSensorRecord rec, int recordReadingId, double lowerThreshold, 
        double upperThreshold) throws Exception {
        if (recordReadingId <= 0) {
            e.set("status", "Ok");
            return true;
        }

        // If our record has got a reading associated, we get request for it
        GetSensorReadingResponseData data = (GetSensorReadingResponseData)m_connector
            .sendMessage(handle, new GetSensorReading(IpmiVersion.V20,
            handle.getCipherSuite(), AuthenticationType.RMCPPlus, recordReadingId));

        double reading = data.getSensorReading(rec);
        String status = data.getSensorState().toString();
        if ("Invalid".equalsIgnoreCase(status)) {
            if (!(lowerThreshold == 0 && upperThreshold == 0) &&
                (reading < lowerThreshold || reading > upperThreshold)) {
                status = "Fault";
            } else {
                status = "Ok";
            }
        }

        e.set("status", status);
        e.set("reading", df.format(reading) + " " + 
            rec.getSensorBaseUnit().toString() + 
            (rec.getRateUnit() != RateUnit.None ? " per " + rec.getRateUnit() : ""));
        return !"Fault".equals(status);
    }

	private boolean getCompactSensorStatus(Entity e, ConnectionHandle handle, 
        CompactSensorRecord rec, int recordReadingId) throws Exception {
        if (recordReadingId <= 0) {
            e.set("status", "Ok");
            return true;
        }

        // If our record has got a reading associated, we get request for it
        GetSensorReadingResponseData data = (GetSensorReadingResponseData)m_connector
            .sendMessage(handle, new GetSensorReading(IpmiVersion.V20,
            handle.getCipherSuite(), AuthenticationType.RMCPPlus, recordReadingId));
        // Get states asserted by the sensor
        String status = data.getSensorState().toString();
		List<ReadingType> events = data.getStatesAsserted(rec.getSensorType(),
            rec.getEventReadingType());
        String s = "";
        for (int i = 0; i < events.size(); ++i) {
            if (s.length() > 0) {
                s += ", ";
            }
            s += events.get(i);
        }
        e.set("status", status);
        e.set("reading", s);
        return "Ok".equalsIgnoreCase(status);
    }

	private GetSdrResponseData getSensorData(ConnectionHandle handle, int reservationId,
        int nextRecId) throws Exception {
		try {
			// BMC capabilities are limited - that means that sometimes the
			// record size exceeds maximum size of the message. Since we don't
			// know what is the size of the record, we try to get
			// whole one first
			return (GetSdrResponseData)m_connector.sendMessage(handle, 
                new GetSdr(IpmiVersion.V20, handle.getCipherSuite(), 
                AuthenticationType.RMCPPlus, reservationId, nextRecId));
		} catch (IPMIException e) {
			// The following error codes mean that record is too large to be
			// sent in one chunk. This means we need to split the data in
			// smaller parts.
			if (e.getCompletionCode() == CompletionCode.CannotRespond
					|| e.getCompletionCode() == CompletionCode.UnspecifiedError) {
                return getSensorDataChunked(handle, reservationId, nextRecId);
			} else {
				throw e;
			}
		} catch (Exception e) {
			throw e;
		}
	}

	private GetSdrResponseData getSensorDataChunked(ConnectionHandle handle, 
        int reservationId, int nextRecId) throws Exception {

        GetSdrResponseData data = (GetSdrResponseData)m_connector.sendMessage(handle, 
            new GetSdr(IpmiVersion.V20, handle.getCipherSuite(), 
            AuthenticationType.RMCPPlus, reservationId, nextRecId, 
            0, INITIAL_CHUNK_SIZE));

        // The record size is 5th byte of the record. It does not take
        // into account the size of the header, so we need to add it.
        int recSize = TypeConverter.byteToInt(data.getSensorRecordData()[4]) + HEADER_SIZE;
        int read = INITIAL_CHUNK_SIZE;
        byte[] result = new byte[recSize];
        System.arraycopy(data.getSensorRecordData(), 0, result, 0,
            data.getSensorRecordData().length);

        // We get the rest of the record in chunks (watch out for
        // exceeding the record size, since this will result in BMC's
        // error.
        while (read < recSize) {
            int bytesToRead = CHUNK_SIZE;
            if (recSize - read < bytesToRead) {
                bytesToRead = recSize - read;
            }
            GetSdrResponseData part = (GetSdrResponseData)m_connector
                .sendMessage(handle, new GetSdr(IpmiVersion.V20,
                    handle.getCipherSuite(), 
                    AuthenticationType.RMCPPlus, reservationId,
                    nextRecId, read, bytesToRead));
            System.arraycopy(part.getSensorRecordData(), 0, result, read, bytesToRead);
            read += bytesToRead;
        }

        data.setSensorRecordData(result);
        return data;
	}
}
