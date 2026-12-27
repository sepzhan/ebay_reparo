package com.veraxsystems.vximpi.test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.veraxsystems.vxipmi.transport.Messenger;
import com.veraxsystems.vxipmi.transport.UdpListener;
import com.veraxsystems.vxipmi.transport.UdpMessage;

public class MockMessenger implements Messenger {

	private List<UdpListener> listeners;
	
	public MockMessenger() {
		listeners = new ArrayList<UdpListener>();
	}

	@Override
	public void send(UdpMessage message) throws IOException {
		Thread thread = new Thread(new Runnable() {
			
			@Override
			public void run() {
				try {
					Thread.sleep((int)(Math.random() * 500.0));
				} catch (InterruptedException e) {
					e.printStackTrace();
				}
				
			}
		});
		thread.start();
	}

	@Override
	public void register(UdpListener listener) {
		listeners.add(listener);
	}

	@Override
	public void unregister(UdpListener listener) {
		listeners.remove(listener);
	}

	@Override
	public void closeConnection() {
		// TODO Auto-generated method stub
		
	}

}
