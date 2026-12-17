package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.Histogram;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/** PM_EXPO=1: where auto exposure settles in one view when it starts three stops too bright and three stops too dark. */
final class ExpoSteps {
	private ExpoSteps() {
	}

	static void run(ClientGameTestContext context, PhotomodeClientTest t) {
		double[][] views = {{0.5, 201.5, -3.0, 0, 10}, {0.5, 203.0, -3.0, 0, 60}, {0.5, 201.5, -3.0, 0, -40}, {-1.5, 201.5, 1.0, -30, 5}};
		for (int v = 0; v < views.length; v++) {
			double[] p = views[v];
			context.runOnClient(mc -> {
				FreeCam.goTo(p[0], p[1], p[2], (float) p[3], (float) p[4], 0.0f);
				FilterSession.setShootModeIndex(1);   // A
			});
			context.waitTicks(80);
			int base = context.computeOnClient(mc -> FilterSession.shutterCellIndex());
			String settled = state(context);
			StringBuilder curve = new StringBuilder();
			context.runOnClient(mc -> FilterSession.setShootModeIndex(3));   // M
			for (int d = -4; d <= 6; d++) {
				int i = base + d;
				context.runOnClient(mc -> FilterSession.setShutterIndex(i));
				context.waitTicks(16);
				curve.append(String.format(java.util.Locale.ROOT, " %+d:%+.2f", d, context.<Float, RuntimeException>computeOnClient(mc -> Histogram.meterStops())));
			}
			String bright = from(context, base + 9);
			String dark = from(context, base - 9);
			t.note("expo: view " + v + ": settles at " + settled + ", from 3 stops brighter " + bright + ", from 3 stops darker " + dark);
			t.note("expo: view " + v + ": meter by shutter step:" + curve);
		}
	}

	private static String from(ClientGameTestContext context, int index) {
		context.runOnClient(mc -> {
			FilterSession.setShootModeIndex(3);
			FilterSession.setShutterIndex(index);
		});
		context.waitTicks(20);
		context.runOnClient(mc -> FilterSession.setShootModeIndex(1));
		context.waitTicks(80);
		return state(context);
	}

	private static String state(ClientGameTestContext context) {
		return context.computeOnClient(mc -> FilterSession.getShutterLabel() + " (step " + FilterSession.shutterCellIndex()
				+ String.format(java.util.Locale.ROOT, ", meter %+.2f)", Histogram.meterStops()));
	}
}
