package com.itsthejimjam.photomode.test.harness.context;

public interface TestDedicatedServerContext extends TestServerContext, AutoCloseable {
	TestDedicatedServerConnection connect();

	@Override
	void close();
}
