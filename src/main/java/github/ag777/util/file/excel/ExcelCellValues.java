package github.ag777.util.file.excel;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Date1904Support;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Workbook;

/** Excel 单元格的原始值与显示文本转换。 */
final class ExcelCellValues {

	private ExcelCellValues() {
	}

	static String rawValue(Cell cell) {
		if (cell == null) {
			return null;
		}
		CellType type = cell.getCellType();
		String value = switch (type == CellType.FORMULA ? cell.getCachedFormulaResultType() : type) {
			case STRING -> cell.getStringCellValue();
			case BOOLEAN -> Boolean.toString(cell.getBooleanCellValue());
			case NUMERIC -> numericText(cell.getNumericCellValue());
			case ERROR -> FormulaError.forInt(cell.getErrorCellValue()).getString();
			default -> null;
		};
		return emptyToNull(value);
	}

	static String displayValue(Cell cell, DataFormatter formatter) {
		if (cell == null) {
			return null;
		}
		if (cell.getCellType() != CellType.FORMULA) {
			return emptyToNull(formatter.formatCellValue(cell));
		}
		// POI 4.1.1 不提供缓存结果模式；不传求值器时要按缓存类型自行格式化。
		return switch (cell.getCachedFormulaResultType()) {
			case NUMERIC -> {
				CellStyle style = cell.getCellStyle();
				yield emptyToNull(formatter.formatRawCellContents(cell.getNumericCellValue(),
						style.getDataFormat(), style.getDataFormatString(), uses1904Dates(cell)));
			}
			case BOOLEAN -> cell.getBooleanCellValue() ? "TRUE" : "FALSE";
			default -> rawValue(cell);
		};
	}

	private static String numericText(double value) {
		long integer = (long) value;
		// Long.MAX_VALUE 转成 double 会向上取整为 2^63，不能仅靠相等判断。
		return value < 0x1p63 && integer == value ? Long.toString(integer) : Double.toString(value);
	}

	private static boolean uses1904Dates(Cell cell) {
		Workbook workbook = cell.getSheet().getWorkbook();
		if (workbook instanceof Date1904Support dateSupport) {
			return dateSupport.isDate1904();
		}
		return workbook instanceof HSSFWorkbook hssf && hssf.getInternalWorkbook().isUsing1904DateWindowing();
	}

	private static String emptyToNull(String value) {
		return value == null || value.isEmpty() ? null : value;
	}
}
