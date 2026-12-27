package com.ebay.cloud.reparo.workflow;

/***
 * Workflow Exception Definition
 * 
 * @author xingczhang
 *
 */
public class WorkflowException extends Exception {

	/**
	 * 
	 */
	private static final long serialVersionUID = 2575030168361667353L;

	public WorkflowException() {
		super();
	}

	public WorkflowException(String message) {
		super(message);
	}

	public WorkflowException(String message, Throwable cause) {
		super(message, cause);
	}

	public WorkflowException(Throwable cause) {
		super(cause);
	}

	public static class NoPendingTaskException extends WorkflowException {

		/**
		 * 
		 */
		private static final long serialVersionUID = 7560019545617244981L;

		public NoPendingTaskException() {
			super();
		}

		public NoPendingTaskException(String message) {
			super(message);
		}

		public NoPendingTaskException(String message, Throwable cause) {
			super(message, cause);
		}

		public NoPendingTaskException(Throwable cause) {
			super(cause);
		}

	}

	public static class TaskNotExistsException extends WorkflowException {

		/**
		 * 
		 */
		private static final long serialVersionUID = 7560019545617244981L;

		public TaskNotExistsException() {
			super();
		}

		public TaskNotExistsException(String message) {
			super(message);
		}

		public TaskNotExistsException(String message, Throwable cause) {
			super(message, cause);
		}

		public TaskNotExistsException(Throwable cause) {
			super(cause);
		}

	}
}
